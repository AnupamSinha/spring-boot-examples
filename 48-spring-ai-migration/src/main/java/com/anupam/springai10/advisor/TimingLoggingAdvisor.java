package com.anupam.springai10.advisor;

import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;

/**
 * Logs the size of the prompt and the elapsed time of each blocking model call.
 *
 * <p>In 1.0 GA an advisor receives a {@link ChatClientRequest} and a {@link CallAdvisorChain} and
 * continues with {@code chain.nextCall(request)}. This class only covers blocking calls. A client that also streams needs
 * a {@code StreamAdvisor} as well.
 *
 * <p>Advisors run lowest order first and see the response last. The memory advisor uses
 * {@code Advisor.DEFAULT_CHAT_MEMORY_PRECEDENCE_ORDER}, a very low number. An advisor with a higher
 * order than that therefore runs after memory and logs the prompt including the stored history.
 */
public class TimingLoggingAdvisor implements CallAdvisor {

    private static final Logger log = LoggerFactory.getLogger(TimingLoggingAdvisor.class);

    private final int order;
    private final AtomicLong calls = new AtomicLong();

    /**
     * Creates the advisor.
     *
     * @param order position in the advisor chain, lower values run first
     */
    public TimingLoggingAdvisor(int order) {
        this.order = order;
    }

    @Override
    public String getName() {
        return "TimingLoggingAdvisor";
    }

    @Override
    public int getOrder() {
        return order;
    }

    /**
     * Number of calls that passed through this advisor.
     *
     * @return the call count
     */
    public long getCalls() {
        return calls.get();
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        calls.incrementAndGet();
        int messages = request.prompt().getInstructions().size();
        long start = System.nanoTime();
        try {
            return chain.nextCall(request);
        }
        finally {
            long millis = (System.nanoTime() - start) / 1_000_000;
            log.info("Model call with {} prompt messages finished in {} ms", messages, millis);
        }
    }
}
