package com.drehverschluss.tradescope.test;

import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import java.util.concurrent.TimeUnit;
import net.minecraft.network.Connection;

/** A slow connection: every packet arrives later, in both directions, in the same order. */
final class Delay extends ChannelDuplexHandler {
    private static final String NAME = "tradescope_tests_delay";
    private final long milliseconds;

    private Delay(long milliseconds) {
        this.milliseconds = milliseconds;
    }

    /** Only while nothing is on its way, or packets would overtake each other. */
    static void set(Connection connection, long milliseconds) {
        var pipeline = connection.channel().pipeline();
        if (pipeline.get(NAME) != null) pipeline.remove(NAME);
        if (milliseconds > 0) pipeline.addBefore("packet_handler", NAME, new Delay(milliseconds));
    }

    @Override
    public void channelRead(ChannelHandlerContext context, Object packet) {
        context.executor().schedule(() -> { if (!context.isRemoved()) context.fireChannelRead(packet); }, milliseconds, TimeUnit.MILLISECONDS);
    }

    @Override
    public void write(ChannelHandlerContext context, Object packet, ChannelPromise promise) {
        context.executor().schedule(() -> { if (!context.isRemoved()) context.writeAndFlush(packet, promise); }, milliseconds, TimeUnit.MILLISECONDS);
    }
}
