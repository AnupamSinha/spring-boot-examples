package com.anupam.redisstreams.web;

import com.anupam.redisstreams.config.StreamProperties;
import com.anupam.redisstreams.core.OrderEventCodec;
import com.anupam.redisstreams.core.StreamOps;
import com.anupam.redisstreams.model.OrderEvent;
import org.springframework.stereotype.Service;

/**
 * Publishes order events with XADD, trimming approximately to the configured MAXLEN in the same command.
 *
 * @author Anupam
 */
@Service
public class OrderProducer {

    private final StreamOps ops;
    private final OrderEventCodec codec;
    private final StreamProperties props;

    /**
     * Creates the producer.
     *
     * @param ops   stream operations
     * @param codec event codec
     * @param props settings
     */
    public OrderProducer(StreamOps ops, OrderEventCodec codec, StreamProperties props) {
        this.ops = ops;
        this.codec = codec;
        this.props = props;
    }

    /**
     * Appends the event to the stream.
     *
     * @param event the event
     * @return the stream entry ID
     */
    public String publish(OrderEvent event) {
        return ops.add(props.key(), codec.encode(event), props.maxStreamLength());
    }
}
