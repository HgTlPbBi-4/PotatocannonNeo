# 第三方代码与致谢 / Third-Party Notices

本文件记录 **Potatocannon Neo**（以下简称"本项目"）在开发过程中参考、改编或调用的第三方作品，
并按各项目的许可要求保留版权声明与许可全文、说明修改情况。

本项目自身以 MIT 许可发布（见根目录 `LICENSE`）。

---

## 1. AdvancedLootInfo（唯一的代码级改编）

| 项 | 内容 |
|---|---|
| 项目 | AdvancedLootInfo |
| 作者 / 版权 | Copyright (c) 2025 Yanny |
| 许可 | MIT |
| 源码 | https://github.com/yanny7/AdvancedLootInfo |

本项目以下文件改编自该项目的 `ali/common-emi` 模块（`com.yanny.ali.emi` 包），**已修改**：

| 本项目文件 | 上游文件 | 修改说明 |
|---|---|---|
| `src/main/java/net/hgtlpbbi/potatocannon_neo/emi/IMouseEvents.java` | `com/yanny/ali/emi/compatibility/IMouseEvents.java` | 接口定义一致（EMI 的 `RecipeScreen` 不会把滚轮/拖拽事件转给自定义控件，此接口用于接收转发事件）；仅包名与注释改写 |
| `src/main/java/net/hgtlpbbi/potatocannon_neo/mixin/client/EmiRecipeScreenMixin.java` | `com/yanny/ali/emi/mixin/MixinRecipeScreen.java` | 改编：同样在 `RecipeScreen.mouseScrolled(DDDD)Z` 与 `mouseDragged(DDIDD)Z` 的 `HEAD` 注入，遍历 `currentPage`、按 `WidgetGroup` 原点换算坐标后转发给 `IMouseEvents`；本项目额外注入 `RecipeScreen.backgroundHeight` 供页面高度自适应使用 |

除上述两处外，本项目未复制该项目其它代码。

### MIT License（AdvancedLootInfo）

```
MIT License

Copyright (c) 2025 Yanny

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

---

## 2. lightningsuperpeashooter（语义参考与运行时接口调用，未复制代码）

| 项 | 内容 |
|---|---|
| 项目 | Lightning Super Peashooter |
| 作者 / 版权 | Copyright (c) Royling（`META-INF/neoforge.mods.toml` 中 `authors="Royling"`） |
| 许可 | MIT（0.2.1 版的 `neoforge.mods.toml` 声明 `license="MIT"`） |
| 源码 / 发布 | https://github.com/roylinglrl/lightningsuperpeashooter |

说明：

- 本项目**没有**复制、内嵌或重新分发该模组的任何源码、类文件或贴图资源。
- 本项目的"电弧"（`arc`）功能是按该模组 `ElectricOrbEntity.applySplashDamage` 的**外部行为**独立实现的
  （以命中点为中心的 AABB 范围溅射、目标数量上限、魔法伤害、排除主人与主目标等）。
- 该模组的闪电链视觉（`LightningChainRenderer.createLightningChain(Vec3, Vec3, int)`）通过
  **运行时反射调用其公开静态方法**实现，本项目不包含其任何代码。
- 上述功能默认关闭（`arc: false`），且仅在该模组存在时启用；该模组缺席时相关代码不会加载。

### MIT License（lightningsuperpeashooter）

```
MIT License

Copyright (c) Royling

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

---

## 3. 仅通过公开 API 使用的依赖（未复制代码）

以下模组未包含任何被复制的代码；本项目仅通过其公开 API 交互，或向目标类注入 mixin。

| 模组 | 许可 | 项目地址 | 本项目的用法 |
|---|---|---|---|
| Create | MIT | https://github.com/Creators-of-Create/Create | 通过 API 读取 `PotatoCannonProjectileType` 注册表；mixin 注入 `PotatoCannonItem`、`PotatoProjectileEntity` 的方法 |
| JEI | MIT | https://github.com/mezz/JustEnoughItems | 使用 `mezz.jei.api` 注册配方类别、配方与催化剂 |
| EMI | MIT | https://github.com/emilyploszaj/emi | 使用 `dev.emi.emi.api` 注册配方；mixin 注入 `RecipeScreen` 以转发滚动/拖拽事件 |


---

## 4. 本项目原创部分

除上文明确标注为改编/参考的文件外，其余代码均为本项目原创，包括但不限于：

`ProjectileTypeData`、`AmmoLines`、`DrillHandler`、`PotatoExplosion`、`BurstContext`、
`SplitDamageHandler`、`ArcHandler`（规划中）、`PotatoProjectilePierceMixin`、
`PotatoProjectileLifetimeMixin`、`PotatoProjectileDrillMixin`、`EntityKillMixin`、
`PotatoProjectileDebugMixin`、`PotatoCannonItemMixin`、`PotatoProjectileEntityMixin`、
`PotatocannonJeiPlugin`、`PotatocannonEmiPlugin`、`AmmoEmiRecipe`、`EmiTextScrollWidget`、
`EmiMixinPlugin`。

其中 `DrillHandler` 的挖掘代价公式（`硬度 × ln(抗爆 + 1)`）与 `SplitDamageHandler` 的
"总伤害守恒分摊"为原创设计。
