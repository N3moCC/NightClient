package dev.nightclient.platform;

import dev.nightclient.runtime.ClientRuntime;
import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
@@LITEAPI_BRIDGE_IMPORTS@@

public final class LiteApiBridge {
    private static final AtomicLong DISCONNECT_EPOCH = new AtomicLong();
    private static volatile WeakReference<ClientPacketListener> activeConnection;

    private LiteApiBridge() {}

    private static ClientPacketListener currentActiveConnection() {
        WeakReference<ClientPacketListener> ref = activeConnection;
        ClientPacketListener conn = ref == null ? null : ref.get();
        return (conn != null && conn.isAcceptingMessages()) ? conn : null;
    }

    public static void onLogin() {
        Minecraft mc = Minecraft.getInstance();
        ClientRuntime runtime = ClientRuntime.get();
        if (runtime == null || mc == null) return;
        boolean remote = mc.getSingleplayerServer() == null && !mc.isLocalServer();
        ClientPacketListener connection = mc.getConnection();
        activeConnection = (remote && connection != null && connection.isAcceptingMessages())
                ? new WeakReference<ClientPacketListener>(connection)
                : null;
        runtime.onServerJoin(remote);
    }

    public static void onDisconnect() {
        DISCONNECT_EPOCH.incrementAndGet();
        activeConnection = null;
        ClientRuntime runtime = ClientRuntime.get();
        if (runtime != null) runtime.onServerDisconnect();
    }

    public static void onPayload(byte[] data) {
        if (data == null || data.length == 0) return;
        final byte[] copy = data;
        final Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        final long epoch = DISCONNECT_EPOCH.get();
        final ClientPacketListener expected = currentActiveConnection();
        if (mc.isSameThread()) {
            deliverPayload(mc, copy, epoch, expected);
        } else {
            mc.execute(() -> deliverPayload(mc, copy, epoch, expected));
        }
    }

    private static void deliverPayload(Minecraft mc, byte[] copy, long epoch, ClientPacketListener expected) {
        if (mc == null || DISCONNECT_EPOCH.get() != epoch) return;
        if (mc.getSingleplayerServer() != null || mc.isLocalServer()) return;
        ClientPacketListener connection = mc.getConnection();
        ClientPacketListener active = currentActiveConnection();
        if (connection == null || active == null || connection != active || !connection.isAcceptingMessages()) return;
        if (expected != null && connection != expected) return;
        ClientRuntime runtime = ClientRuntime.get();
        if (runtime != null) runtime.onLiteApiPayload(copy);
    }

    public static boolean send(String channel, byte[] payload) {
        if (channel == null || payload == null) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return false;
        ClientPacketListener connection = mc.getConnection();
        if (connection == null || !connection.isAcceptingMessages()) return false;
        try {
            @@LITEAPI_SEND_BODY@@
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
