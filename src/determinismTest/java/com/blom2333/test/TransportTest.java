package com.blom2333.test;

import com.blom2333.determinism.ClientInterpolation;
import com.blom2333.determinism.LocalSession;
import com.blom2333.determinism.TickGate;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.util.Util;
import io.netty.bootstrap.Bootstrap;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.*;
import io.netty.channel.local.LocalAddress;
import io.netty.channel.local.LocalChannel;
import io.netty.channel.local.LocalServerChannel;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

import static com.blom2333.test.DeterminismTest.check;

final class TransportTest {
    private static ChannelInboundHandlerAdapter receiver(AtomicInteger last) {
        return new ChannelInboundHandlerAdapter() {
            @Override public void channelRead(ChannelHandlerContext ctx, Object msg) {
                last.set((Integer) msg);
            }
        };
    }

    static void run(Fixture fixture) throws Exception {
        checkStall();
        DefaultEventLoopGroup servers = new DefaultEventLoopGroup(1);
        DefaultEventLoopGroup clients = new DefaultEventLoopGroup(1);
        AtomicInteger toServer = new AtomicInteger(), toClient = new AtomicInteger();
        CompletableFuture<Channel> accepted = new CompletableFuture<>();
        try {
            Channel listener = new ServerBootstrap().group(servers).channel(LocalServerChannel.class)
                    .childHandler(new ChannelInitializer<Channel>() {
                        @Override protected void initChannel(Channel channel) {
                            channel.pipeline().addLast(receiver(toServer));
                            accepted.complete(channel);
                        }
                    }).bind(LocalAddress.ANY).sync().channel();
            Channel client = new Bootstrap().group(clients).channel(LocalChannel.class)
                    .handler(receiver(toClient)).connect(listener.localAddress()).sync().channel();
            Channel server = accepted.get(5, TimeUnit.SECONDS);
            TickGate gate = new TickGate(client.eventLoop(), server.eventLoop());
            for (int i = 1; i <= 256; i++) {
                server.writeAndFlush(i);
                gate.offer(i % 3);
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                int ticks;
                while ((ticks = gate.claim()) == -1) {
                    check(System.nanoTime() < deadline, "client turn timeout");
                    LockSupport.parkNanos(10000);
                }
                check(ticks == i % 3 && gate.claim() == -1 && toClient.get() == i, "server delivery " + i);
                client.writeAndFlush(i);
                gate.complete();
                gate.await(() -> System.nanoTime() < deadline);
                check(toServer.get() == i, "client delivery " + i);
            }
            gate.offer(1);
            gate.close();
            gate.await(() -> true);
            check(gate.claim() == -1, "closed gate");
            checkLan(fixture, client, server);
            client.close().sync();
            listener.close().sync();
            System.out.println("256 Netty local round trips passed");
        } finally {
            clients.shutdownGracefully(0, 5, TimeUnit.SECONDS).sync();
            servers.shutdownGracefully(0, 5, TimeUnit.SECONDS).sync();
        }
    }

    private static void checkStall() {
        TickGate gate = new TickGate(Runnable::run, Runnable::run);
        RenderTickCounter clock = new RenderTickCounter(20, 0);
        StringBuilder order = new StringBuilder();
        gate.frame(0, true, false);
        gate.deferPacket(() -> order.append('A'));
        gate.deferPacket(() -> order.append('B'));
        for (int ms = 10; ms <= 500; ms += 10) {
            int claim = gate.claim();
            gate.frame(ms, claim >= 0, false);
            check(ClientInterpolation.beginFrame(clock, ms, claim, false) == 0, "player tick during stall");
            check(gate.loading(ms) == (ms >= 80) && gate.stalled() == gate.loading(ms), "loading marker");
            check(order.length() == 0, "packet escaped before turn");
        }
        check(clock.tickDelta == 1, "extrapolated past current position");
        gate.offer(1);
        int claim = gate.claim();
        gate.frame(510, claim >= 0, false);
        check(ClientInterpolation.beginFrame(clock, 510, claim, false) == 1, "client catch-up");
        check(order.toString().equals("AB") && !gate.stalled(), "packet delivery on resume");
        gate.frame(520, false, false);
        check(!gate.loading(520), "marker persisted");
        gate.frame(700, true, true);
        check(!gate.loading(900), "marker during pause");
        gate.frame(1000, true, false);
        check(!gate.loading(1000), "marker after pause");
        gate.deferPacket(() -> order.append('C'));
        gate.close();
        check(order.toString().equals("ABC"), "packet stranded at close");
        check(LocalSession.rebase(50, 510) + 50 == 560, "server catch-up");
        check(LocalSession.rebase(560, 561) == 560, "timer drift");
    }

    private static void checkLan(Fixture fixture, Channel client, Channel server) throws Exception {
        check(fixture.isRemote() && fixture.getCurrentPlayerCount() == 1, "solo LAN fixture");
        LocalSession.connect(client);
        LocalSession.login(server);
        TickGate gate = LocalSession.gate();
        try {
            CompletableFuture<Integer> result = CompletableFuture.supplyAsync(() -> {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                int ticks;
                while ((ticks = gate.claim()) == -1 && System.nanoTime() < deadline) {
                    LockSupport.parkNanos(100000);
                }
                if (ticks < 0) LocalSession.disconnect();
                else gate.complete();
                return ticks;
            });
            long before = Util.getMeasuringTimeMs();
            fixture.finishTurn();
            check(result.get(6, TimeUnit.SECONDS) == 1, "lost solo LAN gate");
            check(fixture.getServerStartTime() >= before - 1, "overdue server deadline");
            System.out.println("Solo LAN, stall marker, packet ordering and clock rebase passed");
        } finally {
            LocalSession.disconnect();
        }
    }
}
