# PotatocannonNeo

让 Create 的**马铃薯加农炮**散弹（split）不再"每颗弹丸都吃满伤"。

## 它修的是什么

Create 开火时（`PotatoCannonItem#use`）会为 `split` 生成 N 个**独立**弹丸实体，而每个实体命中时
都拿完整的 `type.damage()`（`PotatoProjectileEntity#onHitEntity`）。所以命中一颗就等于拿到全伤，
三颗全中就是 3 倍。

更糟的是同一轮弹丸**同一刻**到达：无敌帧判定是 `invulnerableTime > 10`，第一颗把 `lastHurt` 写成
满伤、`invulnerableTime` 写成 20，剩下两颗走 `damage <= lastHurt` 分支，`hurt()` 直接返回 false，
于是被 `kill()` 掉——掉落、击退、命中特效全部跳过。结果就是"要么挨 1 份，要么挨 1 份"。

本模组把这件事改成**总量守恒**：每颗吃 `1/split`，并且让同一轮的每一颗都能结算。

## 配置项

### 伤害分摊

| 开关 | 默认 | 作用 |
| --- | --- | --- |
| `enabled` | `true` | 总开关，关掉就完全恢复原版行为 |
| `divisionMode` | `AFTER_ARMOR` | `AFTER_ARMOR`：护甲之后再除，三颗全中 = 一发满伤，分毫不差<br>`BEFORE_ARMOR`：护甲之前就除，每颗单独吃护甲，更像真实散弹、但护甲收益更高 |
| `resetInvulnerability` | `true` | 命中后把无敌帧写成 0，让同一轮后续弹丸能结算 |
| `normalizeKnockback` | `true` | 击退也除 `split`，避免三颗全中打出 3 倍击退 |
| `debugLog` | `false` | 在日志里打印原始伤害与拆分结果 |

### 瞄准与散布

| 开关 | 默认 | 作用 |
| --- | --- | --- |
| `aimFromEyes` | `true` | 弹丸从眼睛出膛、方向严格沿准心，远距离不再"近偏右远偏左" |
| `barrelForwardOffset` | `1.5` | 出膛点沿视线前伸多少格。调小可减少贴墙开枪时弹丸生成进方块里，代价是看得见弹丸从脸前冒出来 |
| `spreadMode` | `RANDOM_DISC` | 散弹的横向形状，见下表 |
| `defaultSpreadDegrees` | `2.7` | 弹种文件没写 `spread` 时的兜底半角（度）。2.7° ≡ 原版写死的 0.1 横向速度；0 = 不散 |

按弹种指定散布，直接在 Create 的弹种 json 里加一个 `spread` 字段（单位是**半角、度**）：

```json
{
  "items": "minecraft:sweet_berries",
  "damage": 3,
  "knockback": 0.1,
  "split": 15,
  "velocity_multiplier": 1.05,
  "spread": 4.0
}
```

文件位置是 `data/<任意命名空间>/create/potato_projectile/type/<名字>.json`（原版的定义在
`create` 命名空间下，想覆盖就复制一份到自己的数据包里改）。Create 自己的 codec 会静默忽略 `spread`，
所以加进去不会报错；读取它的是本模组的重载监听器，`/reload` 之后立即生效。

- 单位换算：`半角 θ` 对应横向速度 `tan(θ) × 弹速`，与弹种速度无关。原版 0.1 在
  `velocity_multiplier = 1.05` 下正好是 2.7°。
- 显式写 `0` = 该弹种完全不散；不写 = 用 `defaultSpreadDegrees`。
- `items` 支持单个 id 或 id 数组；tag 写法（`"#minecraft:..."`）暂不支持，会被跳过并告警。

`spreadMode` 的三个取值：

| 值 | 形状 |
| --- | --- |
| `KEEP` | Create 原版：角度等分、半径固定，就是那个**空心圆环** |
| `RANDOM_ANGLE` | 角度随机、半径固定 0.1：环被打散成云，圆心依旧打不到 |
| `RANDOM_DISC` | 角度与半径都随机（半径按 `sqrt` 取样、面积均匀）：**实心圆盘** |



改后每个弹种的上限（单体、无护甲、全中）：

| 弹种 | damage / split | 改前 | 改后 |
| --- | --- | --- | --- |
| 马铃薯 | 5 / 1 | 5 | 5（不变） |
| 甜浆果 | 3 / 3 | 3（再多也只有 3） | 每颗 1，全中 3 |
| 巧克力浆果 | 4 / 3 | 4 | 每颗 1.333，全中 4 |
| 发光浆果 | 2 / 2 | 2 | 每颗 1，全中 2 |

`split == 1` 的弹种（绝大多数）走的是完全相同的代码路径——本模组直接 return，一点不碰。

## 实现方式

### 1. 伤害分摊：纯 NeoForge 事件（不 Mixin、不改 Create 的 jar、不需要数据包）

- `LivingIncomingDamageEvent`（`LivingEntity#hurt` 里、护甲前、无敌帧判定前）
  - `BEFORE_ARMOR` 时 `setAmount(amount / split)`
  - `setInvulnerabilityTicks(0)`
- `LivingDamageEvent.Pre`（`actuallyHurt` 里、护甲后）
  - `AFTER_ARMOR` 时 `setNewDamage(damage / split)`
- `LivingKnockBackEvent`（本身不带伤害来源，靠"同一刻刚被散弹命中"的标记认领）

伤害来源的识别：`source.getDirectEntity() instanceof PotatoProjectileEntity` 且
`getProjectileType().split() > 1`。

### 2. 瞄准与散布：一个 Mixin

`PotatoCannonItemMixin` 用 MixinExtras 的 `@WrapOperation`（原生 `@Redirect` 需要的 `Operation`
类不在 NeoForge 自带的精简 mixin API 里）包住 `PotatoCannonItem#use` 内的三处调用：

- `ShootableGadgetItemMethods.getGunBarrelVec`
  - 第一处 `(0.75, -0.15, 1.5)` → 换成 `(0, 0, barrelForwardOffset)`，去掉右偏和下偏
  - 第二处 `(-0.05, 0, 0)` → 直接返回眼睛位置，让 `correction` 精确归零
- `VecHelper.lookAt(offset, motion)` → 返回零向量，抵消原版那圈"等角度正多边形"的横向踢腿
- `Level.addFreshEntity(projectile)` → 在弹丸真正进世界前，按 `spread` 给它一个圆锥内的随机横向速度
  （只对 `split > 1` 生效；这是循环里唯一每颗弹丸都会经过的位置，所以早先直接改 `lookAt` 的方案
  只能覆盖散弹，而现在单发弹种也有能力覆盖，只是按需求没启用）

两处 `getGunBarrelVec` 靠参数 `x` 的正负区分，不依赖 ordinal。

**注意包名**：`getGunBarrelVec` 在 6.0.10 运行时位于 `...equipment.zapper` 包，而不是源码树里的
`...potatoCannon` 包；`VecHelper` 在 ponder 的嵌套 jar 里（`net.createmod.catnip.math`）。

目标字符串是按 Create 1.21.1-6.0.10 的字节码写死的，`@WrapOperation` 是硬注入：换 Create 版本后
若这些调用消失，注入会**直接抛错崩游戏**（不会悄悄失效）。升级 Create 后必须重验——最快的办法是
给运行配置加 `-Dmixin.debug.export=true`（或设环境变量 `JAVA_TOOL_OPTIONS`），启动一次后 `javap`
看 `run/.mixin.out` 里导出的 `PotatoCannonItem.class` 是否出现
`wrapOperation$...$pcn$aim` / `$pcn$suppressVanillaRing` / `$pcn$spread`。


### 3. 读取 `spread` 字段：一个数据重载监听器

`SpreadData` 继承 `SimpleJsonResourceReloadListener`，扫描 `data/*/create/potato_projectile/type/**.json`，
把每个文件的 `spread` 与 `items` 读成 `物品 id → 半角(度)` 的表；通过 `AddReloadListenerEvent`
（游戏总线）注册，所以 `/reload` 后立即更新。开火时用弹丸实体上的 `getItem()` 查表。

之所以要自己读：Create 的 `PotatoCannonProjectileType.CODEC` 是 `RecordCodecBuilder`，只取它认识的
字段，未知字段被静默丢弃，所以原版永远看不到 `spread`，也不会因此报错。

启动/重载后日志里会出现 `[potatocannon_neo] 散布数据已加载：N 个物品，兜底 X 度`，可据此确认读到几条。

## 构建

```powershell
# 需要 JDK 21
.\gradlew.bat build
```

产物：`build/libs/potatocannon_neo-1.0.jar`。

编译依赖用 `run/mods/create-1.21.1-6.0.10.jar`（`compileOnly`，不会打进本模组）。

## 安装

1. 把 `potatocannon_neo-1.0.jar` 丢进 `mods/`
2. 需要 Create `[6.0.0,)` + NeoForge 21.1.x + MC 1.21.1
3. 首次启动会在 `config/potatocannon_neo-common.toml` 生成配置

## 已知副作用

- 一发散弹现在会有 3 次命中的音效/受击动画（三颗真的各自结算了）。想要安静可以自己把
  `resetInvulnerability` 关掉，代价是又变回"只有第一颗算数"。
- 因为要按弹种区分，而 `create:potato_cannon` 是所有弹种共用的同一个 DamageType，
  所以本模组只能靠弹丸实体上的 `split()` 来分辨，无法做"只对某几种弹丸生效"的配置。
- 散布改成 `RANDOM_DISC` 后，环心不再是空的：远距离正对目标更容易命中一颗，但 `split` 大的弹种
  单颗更分散，贴脸打小目标可能反而不如原来"三颗围成一圈"稳。想回到原版手感把 `spreadMode`
  设成 `KEEP` 即可。

