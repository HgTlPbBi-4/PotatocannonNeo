package net.hgtlpbbi.potatocannon_neo;

import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 钻地：撞到方块时按弹种数据里的 {@code drill} 预算逐格钻穿，钻穿了就不死、继续飞。
 *
 * <p>每一格的消耗是 {@code 硬度 × ln(爆炸抗性 + 1)}：
 * 硬度决定"这个方块有多硬"，对数项让爆炸抗性也参与、但不会喧宾夺主（黑曜石 354.6、玻璃 0.08）。
 * 硬度为 0 的方块（花草、火把、红石线）消耗就是 0，也就是免费穿过。
 *
 * <p>破坏方块完全复刻机械动力 {@code BlockHelper#destroyBlockAs} 的口径：
 * 破坏粒子/音效、{@code Block.dropResources(state, level, pos, null)}（**无玩家、空工具、纯战利品表**，
 * 且 NeoForge 会在这条路径里发 {@code BlockDropsEvent}，被其它模组修改的掉落会生效）、
 * 最后 {@code setBlockAndUpdate(pos, fluidState.createLegacyBlock())}（有流体就保留流体）。
 *
 * <p>死亡（硬度小于 0、预算不够、钻满 {@code drill_max_blocks} 格）不在这里处理：
 * 直接把结果交回调用方，让 Create 原本的收尾流程照常跑，弹药照常掉落、爆炸照常由 {@code kill()} 触发。
 */
public final class DrillHandler {

    private DrillHandler() {
    }

    public enum Outcome {
        /** 没有钻地能力、或者没有可钻的方块：交回 Create 原本的命中方块逻辑。 */
        IGNORE,
        /** 方块已被钻掉，弹丸继续飞（调用方要拦下 Create 的收尾）。 */
        CONTINUE,
        /** 钻不动（基岩 / 预算不够 / 钻满上限）：交给 Create 原本的逻辑，弹丸照常死亡。 */
        DIE
    }

    /** 每发弹丸各自的钻地状态，由 Mixin 以 {@code @Unique} 字段持有。 */
    public static final class State {

        private boolean initialized;
        /** 剩余钻地值；-1 表示还没读过数据。 */
        private double remaining = -1.0;
        /** 已经钻掉多少格。 */
        private int broken;
        /** 上一次播放破坏特效的游戏刻，用来节流。 */
        private long lastEffectTick = -1L;
    }

    public static Outcome process(State state, PotatoProjectileEntity projectile, BlockHitResult hit) {
        if (!(projectile.level() instanceof ServerLevel level)) {
            return Outcome.IGNORE;
        }
        if (!state.initialized) {
            state.initialized = true;
            state.remaining = ProjectileTypeData.drillFor(projectile.getItem());
        }
        if (!(state.remaining > 0.0)) {
            return Outcome.IGNORE;
        }

        BlockPos pos = hit.getBlockPos();
        BlockState blockState = level.getBlockState(pos);
        if (blockState.isAir() || !blockState.getFluidState().isEmpty()) {
            // 空气/液体没有可钻的东西，直接穿过去、不消耗预算
            return Outcome.CONTINUE;
        }

        float hardness = blockState.getDestroySpeed(level, pos);
        if (hardness < 0.0F) {
            if (Config.debug) {
                Potatocannon_neo.LOGGER.info("[potatocannon_neo] 钻不动 {}（硬度 {}），弹丸结束",
                    blockState.getBlock(), hardness);
            }
            return Outcome.DIE;
        }

        double cost = drillCost(blockState, hardness);
        if (cost > state.remaining) {
            if (Config.debug) {
                Potatocannon_neo.LOGGER.info("[potatocannon_neo] 钻地值不足：{} 需要 {}，只剩 {}",
                    blockState.getBlock(), String.format(java.util.Locale.ROOT, "%.4f", cost),
                    String.format(java.util.Locale.ROOT, "%.4f", state.remaining));
            }
            return Outcome.DIE;
        }

        state.remaining -= cost;
        state.broken++;
        breakBlock(state, level, projectile, pos, blockState);

        int maxBlocks = ProjectileTypeData.drillMaxBlocksFor(projectile.getItem());
        if (maxBlocks > 0 && state.broken >= maxBlocks) {
            if (Config.debug) {
                Potatocannon_neo.LOGGER.info("[potatocannon_neo] 钻满 {} 格，弹丸结束", maxBlocks);
            }
            return Outcome.DIE;
        }
        return Outcome.CONTINUE;
    }

    /**
     * 一格的消耗：{@code 硬度 × ln(爆炸抗性 + 1)}。
     *
     * <p>这里刻意用与位置无关的 {@link Block#getExplosionResistance()}（带
     * {@code @Deprecated //Forge: Use more sensitive version} 注解的那个）。因为我们希望
     * "钻地值"是一个稳定的、可以在 JEI 页面上写死的数字；如果改用位置敏感的版本
     * （{@code blockState.getExplosionResistance(level, pos, explosion)}），同一个方块在不同
     * 位置的消耗会变，页面上的数字就不再可信了。
     */
    @SuppressWarnings("deprecation")
    public static double drillCost(BlockState blockState, float hardness) {
        double resistance = blockState.getBlock()
            .getExplosionResistance();
        return hardness * Math.log(resistance + 1.0);
    }

    private static void breakBlock(State state, ServerLevel level, PotatoProjectileEntity projectile, BlockPos pos,
        BlockState blockState) {
        FluidState fluidState = level.getFluidState(pos);

        if (shouldPlayEffect(state, level)) {
            level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(blockState));
        }

        boolean drops = ProjectileTypeData.drillDropsFor(projectile.getItem())
            && level.getGameRules()
                .getBoolean(GameRules.RULE_DOBLOCKDROPS);
        if (drops) {
            // 与机械动力动态结构拆解时的掉落完全一致：无玩家、空工具、纯战利品表，且会发 BlockDropsEvent
            Block.dropResources(blockState, level, pos, null);
        }

        level.setBlockAndUpdate(pos, fluidState.createLegacyBlock());

        if (Config.debug) {
            Potatocannon_neo.LOGGER.info("[potatocannon_neo] 钻掉 {} @ {}，剩余钻地值 {}",
                blockState.getBlock(), pos, String.format(java.util.Locale.ROOT, "%.4f", state.remaining));
        }
    }

    private static boolean shouldPlayEffect(State state, ServerLevel level) {
        if (!Config.drillEffectThrottle) {
            return true;
        }
        long now = level.getGameTime();
        if (state.lastEffectTick == now) {
            return false;
        }
        state.lastEffectTick = now;
        return true;
    }
}
