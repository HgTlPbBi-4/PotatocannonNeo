package net.hgtlpbbi.potatocannon_neo.mixin;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

/**
 * Applies the EMI compat mixins only when EMI is installed. Without this guard the mixin would
 * fail to resolve its target class on a JEI-only client.
 */
public class EmiMixinPlugin implements IMixinConfigPlugin {

	/** A class that only exists inside EMI. */
	private static final String EMI_MARKER_CLASS = "dev/emi/emi/api/EmiPlugin";

	private boolean emiPresent;

	@Override
	public void onLoad(String mixinPackage) {
		try {
			MixinService.getService()
				.getBytecodeProvider()
				.getClassNode(EMI_MARKER_CLASS);
			this.emiPresent = true;
		} catch (ClassNotFoundException | IOException e) {
			this.emiPresent = false;
		}
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		return this.emiPresent;
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}
}
