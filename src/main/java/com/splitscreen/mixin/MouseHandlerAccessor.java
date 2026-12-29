package com.splitscreen.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(MouseHandler.class)
public interface MouseHandlerAccessor {
    @Invoker("onMove")
    void splitscreen$onMove(long window, double x, double y);

    @Invoker("onPress")
    void splitscreen$onPress(long window, int button, int action, int modifiers);

    @Invoker("onScroll")
    void splitscreen$onScroll(long window, double horizontal, double vertical);
}
