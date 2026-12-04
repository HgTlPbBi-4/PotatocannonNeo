package net.hgtlpbbi.potatocannon_neo;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.simibubi.create.content.equipment.potatoCannon.PotatoCannonItem;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 连发（burst）的调度器。
 *
 * <p>Create 的 {@code PotatoCannonItem#use} 一次扳机只打一轮。连发的做法是：开火时记下
 * 「还欠几轮、间隔多少刻」，之后每过完一个服务端 tick 就把 {@code use} 重新调一次，让 Create
 * 自己走完整的生成流程（重新读弹药、重新算散布与穿透、重新播音效）。这样做的好处是后续几轮
 * 与第一轮行为完全一致，不需要复制 Create 的弹道代码。
 *
 * <p>重入期间 {@link #replaying()} 为真，{@code PotatoCannonItemMixin} 借此跳过弹药扣减与
 * 耐久扣减，所以一次扳机只消耗 1 个弹药、1 点耐久。
 */
@EventBusSubscriber(modid = Potatocannon_neo.MODID)
public final class BurstContext {

	/** 一条待发射的连发链。{@code dueTick} 是下一次开火的服务端 tick。 */
	private record Pending(UUID playerId, int remaining, int interval, int dueTick) {
	}

	private static final List<Pending> PENDING = new ArrayList<>();

	private static boolean replaying;
	private static UUID lastVolleyPlayer;
	private static int lastVolleyTick = Integer.MIN_VALUE;

	private BurstContext() {
	}

	/** 当前是否正处在「连发的后续几轮」里。 */
	public static boolean replaying() {
		return replaying;
	}

	/**
	 * 一轮齐射生成第一颗弹丸时调用：如果这个弹种配了 {@code burst > 1}，就把剩下的几轮排进队列。
	 *
	 * <p>同一 tick 内同一个玩家的多次调用只记一次（一次扳机会生成 {@code split} 颗弹丸，
	 * 每颗都会走到这个入口）。
	 */
	public static void noteVolley(ServerPlayer player, ItemStack ammo) {
		if (replaying) {
			return;
		}
		int shots = ProjectileTypeData.burstFor(ammo);
		if (shots <= 1) {
			return;
		}
		MinecraftServer server = player.serverLevel()
			.getServer();
		if (server == null) {
			return;
		}
		int now = server.getTickCount();
		if (player.getUUID()
			.equals(lastVolleyPlayer) && lastVolleyTick == now) {
			return;
		}
		lastVolleyPlayer = player.getUUID();
		lastVolleyTick = now;

		int interval = ProjectileTypeData.burstIntervalFor(ammo);
		PENDING.add(new Pending(player.getUUID(), shots - 1, interval, now + Math.max(1, interval)));
		if (Config.debug) {
			Potatocannon_neo.LOGGER.info("[potatocannon_neo] 连发排队：{} 轮，间隔 {} 刻", shots - 1, interval);
		}
	}

	@SubscribeEvent
	public static void onServerTick(ServerTickEvent.Post event) {
		if (PENDING.isEmpty()) {
			return;
		}
		MinecraftServer server = event.getServer();
		int now = server.getTickCount();
		List<Pending> keep = new ArrayList<>(PENDING.size());

		for (Pending pending : PENDING) {
			if (pending.dueTick() > now) {
				keep.add(pending);
				continue;
			}
			ServerPlayer player = server.getPlayerList()
				.getPlayer(pending.playerId());
			if (player == null) {
				continue;
			}
			if (pending.interval() <= 0) {
				// 间隔 0 = 同一刻全部打出
				int fired = 0;
				while (fired < pending.remaining() && !player.isRemoved()) {
					if (!fire(player)) {
						break;
					}
					fired++;
				}
				continue;
			}
			fire(player);
			int left = pending.remaining() - 1;
			if (left > 0) {
				keep.add(new Pending(pending.playerId(), left, pending.interval(), now + pending.interval()));
			}
		}

		PENDING.clear();
		PENDING.addAll(keep);
	}

	/**
	 * 重新走一遍 Create 的开火流程。手里已经没加农炮（换手、被拿走）时返回 false，让队列结束。
	 */
	private static boolean fire(ServerPlayer player) {
		InteractionHand hand = null;
		if (player.getMainHandItem()
			.getItem() instanceof PotatoCannonItem) {
			hand = InteractionHand.MAIN_HAND;
		} else if (player.getOffhandItem()
			.getItem() instanceof PotatoCannonItem) {
			hand = InteractionHand.OFF_HAND;
		}
		if (hand == null) {
			return false;
		}
		ItemStack held = player.getItemInHand(hand);
		if (!(held.getItem() instanceof PotatoCannonItem cannon)) {
			return false;
		}

		replaying = true;
		try {
			cannon.use(player.serverLevel(), player, hand);
		} finally {
			replaying = false;
		}
		return true;
	}
}
