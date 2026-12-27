package com.blom2333.determinism;

import io.netty.channel.Channel;
import net.minecraft.server.MinecraftServer;

/** A solo host stays paired even when opening the world to LAN for cheats. */
public final class LocalSession {
    private static volatile LocalSession active;
    private final Channel client;
    private Channel server;
    private volatile TickGate gate;

    private LocalSession(Channel client) { this.client = client; }

    public static void connect(Channel client) {
        disconnect();
        active = new LocalSession(client);
    }

    public static void login(Channel server) {
        LocalSession session = active;
        if (session != null) {
            session.server = server;
            session.gate = new TickGate(session.client.eventLoop(), server.eventLoop());
        }
    }

    public static TickGate gate() {
        LocalSession session = active;
        return session == null ? null : session.gate;
    }

    public static void disconnect() {
        LocalSession old = active;
        active = null;
        if (old != null && old.gate != null) old.gate.close();
    }

    /** Keep normal timer rounding, discard elapsed wall time on an overrun. */
    public static long rebase(long deadline, long now) {
        return now - deadline > 1L ? now : deadline;
    }

    public static boolean exchange(MinecraftServer server, Runnable pace) {
        LocalSession session = active;
        if (session == null || session.gate == null) return false;
        int players = server.getCurrentPlayerCount();
        if (players > 1 || !session.server.isOpen() || !session.client.isOpen()) {
            disconnect();
            return false;
        }
        if (players == 0) return false;
        TickGate gate = session.gate;
        pace.run();
        if (active != session || !server.isRunning()) return false;
        gate.offer(DeterministicSources.control().clientTicks(DeterministicSources.tick()));
        gate.await(() -> active == session && session.server.isOpen() && session.client.isOpen() && server.isRunning());
        if (!session.server.isOpen() || !session.client.isOpen()) disconnect();
        return true;
    }
}
