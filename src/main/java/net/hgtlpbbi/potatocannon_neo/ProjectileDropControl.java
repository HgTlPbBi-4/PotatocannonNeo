package net.hgtlpbbi.potatocannon_neo;

/**
 * 由 {@code PotatoProjectilePierceMixin} 在弹丸实体上实现的开关：置位后，这发弹丸命中时
 * 不再掉落 {@code drop_stack}、也不做「土豆回收」判定。
 *
 * <p>连发时只有第一轮是「真正消耗弹药的那一发」，后续几轮由 {@link BurstContext} 重入
 * {@code PotatoCannonItem#use} 生成；每次重入都会掉落一份 {@code drop_stack}，所以要在生成
 * 时就把它关掉。
 *
 * <p>注意：这个接口必须放在 mixin 包之外。Mixin 会把「已声明 mixin 包」里的类当作
 * mixin 处理，模组代码直接引用那里面的类会抛
 * {@code IllegalClassLoadError: ... is in a defined mixin package ... cannot be referenced directly}。
 */
public interface ProjectileDropControl {

	void pcn$setSuppressDrops(boolean suppress);

	boolean pcn$getSuppressDrops();
}
