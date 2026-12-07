package com.github.aruma256.pocketpalette.neoforge.test;

import java.lang.reflect.Method;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/**
 * Drives the client from the test thread, standing in for Fabric's ClientGameTestContext.
 * Unlike Fabric's, the game keeps running between calls, so tests must wait for results.
 */
final class ClientGameTestContext {
    static final int DEFAULT_TIMEOUT = 200;
    private static final int WORLD_TIMEOUT = 1200;
    private static final long TASK_TIMEOUT_SECONDS = 60;

    private final AtomicInteger ticks = new AtomicInteger();
    private final Method onPress = mouseHandlerMethod("onPress", long.class, int.class, int.class, int.class);
    private final Method onScroll = mouseHandlerMethod("onScroll", long.class, double.class, double.class);
    private final Method onMove = mouseHandlerMethod("onMove", long.class, double.class, double.class);

    private static Method mouseHandlerMethod(String name, Class<?>... parameterTypes) {
        try {
            Method method = MouseHandler.class.getDeclaredMethod(name, parameterTypes);
            method.setAccessible(true);
            return method;
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    void onTick() {
        ticks.incrementAndGet();
    }

    /** Someone using the machine must not move the cursor or press keys during a local run. */
    void blockRealInput() {
        runOnClient(client -> {
            long window = client.getWindow().getWindow();
            GLFW.glfwSetKeyCallback(window, null);
            GLFW.glfwSetCharModsCallback(window, null);
            GLFW.glfwSetCursorPosCallback(window, null);
            GLFW.glfwSetMouseButtonCallback(window, null);
            GLFW.glfwSetScrollCallback(window, null);
        });
    }

    void createWorld() {
        runOnClient(client -> client.createWorldOpenFlows().createFreshLevel(
                "client-game-test",
                new LevelSettings("client-game-test", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true,
                        new GameRules(), WorldDataConfiguration.DEFAULT),
                WorldOptions.defaultWithRandomSeed(),
                registryAccess -> registryAccess.registryOrThrow(Registries.WORLD_PRESET)
                        .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                client.screen));
        waitFor(client -> client.player != null && client.level != null && client.screen == null, WORLD_TIMEOUT);
    }

    <T> T computeOnClient(Function<Minecraft, T> task) {
        Minecraft client = Minecraft.getInstance();
        CompletableFuture<T> future = new CompletableFuture<>();
        client.execute(() -> {
            try {
                future.complete(task.apply(client));
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        return await(future);
    }

    void runOnClient(Consumer<Minecraft> task) {
        computeOnClient(client -> {
            task.accept(client);
            return null;
        });
    }

    <T> T computeOnServer(Function<MinecraftServer, T> task) {
        MinecraftServer server = computeOnClient(Minecraft::getSingleplayerServer);
        return await(CompletableFuture.supplyAsync(() -> task.apply(server), server));
    }

    void runOnServer(Consumer<MinecraftServer> task) {
        computeOnServer(server -> {
            task.accept(server);
            return null;
        });
    }

    private static <T> T await(CompletableFuture<T> future) {
        try {
            return future.get(TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError("Task on the game thread failed", e);
        }
    }

    void waitTick() {
        waitTicks(1);
    }

    void waitTicks(int count) {
        int target = ticks.get() + count;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TASK_TIMEOUT_SECONDS);
        while (ticks.get() < target) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Client stopped ticking");
            }
            pause();
        }
    }

    void waitFor(Predicate<Minecraft> condition) {
        waitFor(condition, DEFAULT_TIMEOUT);
    }

    private void waitFor(Predicate<Minecraft> condition, int timeoutTicks) {
        int deadline = ticks.get() + timeoutTicks;
        while (!computeOnClient(condition::test)) {
            if (ticks.get() >= deadline) {
                throw new AssertionError("Condition not met within " + timeoutTicks + " ticks");
            }
            pause();
        }
    }

    private static void pause() {
        try {
            Thread.sleep(10);
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
    }

    void takeScreenshot(String name) {
        runOnClient(client -> Screenshot.grab(client.gameDirectory, name + ".png", client.getMainRenderTarget(), message -> {}));
    }

    void holdKey(int key) {
        sendInput(InputConstants.Type.KEYSYM.getOrCreate(key), GLFW.GLFW_PRESS);
    }

    void releaseKey(int key) {
        sendInput(InputConstants.Type.KEYSYM.getOrCreate(key), GLFW.GLFW_RELEASE);
    }

    void pressKey(int key) {
        pressKey(InputConstants.Type.KEYSYM.getOrCreate(key));
    }

    void pressKey(InputConstants.Key key) {
        sendInput(key, GLFW.GLFW_PRESS);
        waitTick();
        sendInput(key, GLFW.GLFW_RELEASE);
    }

    private void sendInput(InputConstants.Key key, int action) {
        runOnClient(client -> {
            long window = client.getWindow().getWindow();
            if (key.getType() == InputConstants.Type.MOUSE) {
                invoke(onPress, client, window, key.getValue(), action, 0);
            } else {
                client.keyboardHandler.keyPress(window, key.getValue(), GLFW.glfwGetKeyScancode(key.getValue()), action, 0);
            }
        });
    }

    void scroll(double amount) {
        runOnClient(client -> invoke(onScroll, client, client.getWindow().getWindow(), 0.0, amount));
    }

    void setCursorPos(double x, double y) {
        runOnClient(client -> invoke(onMove, client, client.getWindow().getWindow(), x, y));
    }

    private static void invoke(Method mouseHandlerMethod, Minecraft client, Object... args) {
        try {
            mouseHandlerMethod.invoke(client.mouseHandler, args);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
