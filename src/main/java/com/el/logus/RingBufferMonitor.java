package com.el.logus;

import com.lmax.disruptor.RingBuffer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.async.AsyncLoggerContext;
import org.apache.logging.log4j.core.impl.Log4jContextFactory;
import org.apache.logging.log4j.core.selector.ContextSelector;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Component
public class RingBufferMonitor {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final String LOG_FILE = "logs/logus.log";

    private volatile RingBuffer<?> ringBuffer;

    @Scheduled(fixedRate = 50)
    public void logBufferStats() {
        if (ringBuffer == null) {
            ringBuffer = resolveRingBuffer();
            if (ringBuffer == null) return;
            writeDirect("Ring buffer monitor initialized, buffer size: " + ringBuffer.getBufferSize());
        }
        writeDirect(String.format("Ring buffer remaining capacity: %d / %d",
                ringBuffer.remainingCapacity(), ringBuffer.getBufferSize()));
    }

    // Write directly to the log file, bypassing Log4j2's ring buffer.
    // This ensures stats are captured even when the ring buffer is saturated.
    private void writeDirect(String message) {
        String line = String.format("%s [%s] INFO  %s - %s%n",
                FMT.format(LocalDateTime.now()),
                Thread.currentThread().getName(),
                RingBufferMonitor.class.getName(),
                message);
        try (PrintWriter pw = new PrintWriter(new FileWriter(LOG_FILE, true))) {
            pw.print(line);
        } catch (Exception e) {
            System.err.println("RingBufferMonitor failed to write: " + e.getMessage());
        }
        System.out.print(line);
    }

    private RingBuffer<?> resolveRingBuffer() {
        try {
            ContextSelector selector = ((Log4jContextFactory) LogManager.getFactory()).getSelector();

            AsyncLoggerContext asyncCtx = selector.getLoggerContexts().stream()
                    .filter(c -> c instanceof AsyncLoggerContext)
                    .map(c -> (AsyncLoggerContext) c)
                    .findFirst()
                    .orElse(null);

            if (asyncCtx == null) {
                writeDirect("WARN: No AsyncLoggerContext found — is AsyncLoggerContextSelector active? Selector: "
                        + selector.getClass().getName());
                return null;
            }

            Field disruptorWrapperField = AsyncLoggerContext.class.getDeclaredField("loggerDisruptor");
            disruptorWrapperField.setAccessible(true);
            Object asyncLoggerDisruptor = disruptorWrapperField.get(asyncCtx);

            Field lmaxDisruptorField = asyncLoggerDisruptor.getClass().getDeclaredField("disruptor");
            lmaxDisruptorField.setAccessible(true);
            Object lmaxDisruptor = lmaxDisruptorField.get(asyncLoggerDisruptor);

            if (lmaxDisruptor == null) return null;

            return (RingBuffer<?>) lmaxDisruptor.getClass().getMethod("getRingBuffer").invoke(lmaxDisruptor);
        } catch (Exception e) {
            writeDirect("WARN: Could not access ring buffer — " + e.getMessage());
            return null;
        }
    }
}
