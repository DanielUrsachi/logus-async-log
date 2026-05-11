# TLDR
AsyncLogger and AsyncAppender are at the same level of safety in terms of losing logs, both become sync when full, but if OOM, there is a risk for losing logs sitting in buffer, if OOM exception is thrown by the log itself, (else there are handlers to drain bugger on exit).
</br>
AsyncLogger is usually 9x faster but for line, class info - 1.5-2x faster, and eats more heap memory.
</br>
immediateFlush=false - faster and safe in case log is already in kernel buffer.


![img.png](img.png)
# The core architectural difference
The fundamental split is where in the pipeline the async boundary sits. AsyncAppender wraps any downstream appender — the logger itself is still synchronous, and the event only becomes async when it hits the appender layer. AsyncLogger makes the logger itself async, so the calling thread returns almost immediately after writing into the ring buffer, and the entire downstream path (layout formatting, I/O) runs on the background thread.
# Queue mechanism
**AsyncAppender** uses java.util.concurrent.ArrayBlockingQueue. This is a standard Java bounded queue with an intrinsic lock — every offer() and poll() acquires that lock, which means producers and the consumer thread contend over it. Under high concurrency this lock becomes a bottleneck and introduces latency spikes.
**AsyncLogger** uses the LMAX Disruptor, a ring buffer designed around mechanical sympathy principles. Producers claim a slot using a compare-and-swap (CAS) operation rather than a lock, cache lines are padded to prevent false sharing between producer and consumer cursors, and the consumer uses a configurable wait strategy (spinning, yielding, or sleeping) instead of a blocking dequeue. The result is dramatically lower contention and more consistent latency under load.
# Throughput and latency
Log4j2's own benchmarks show roughly:
</br>
</br>
Sync logger: ~260K msg/sec
</br>
AsyncAppender: ~2M msg/sec
</br>
AsyncLogger (all-async): ~18M msg/sec
</br>
</br>
More importantly than raw throughput, AsyncLogger has far lower tail latency. Because there's no lock, a burst of log calls from multiple threads doesn't serialize — they CAS into different ring buffer slots simultaneously. AsyncAppender producers will queue up waiting for the lock.
# Garbage-free logging
This is an underappreciated difference. Log4j2 supports a garbage-free mode where log event objects are pre-allocated and reused from a thread-local pool, avoiding GC pressure entirely during steady-state logging. AsyncLogger supports garbage-free logging. AsyncAppender does not. In GC-sensitive applications (latency-critical services, real-time systems), this alone can decide the choice.
Location in the logger hierarchy
With AsyncAppender, the log level check, message formatting logic, and MDC/NDC context capture all still happen synchronously on the calling thread — only the actual I/O is offloaded. With AsyncLogger, all of that downstream work is handed off to the background thread, including marker resolution and layout rendering. The calling thread does the bare minimum (capture the log event, claim a ring buffer slot, return). This means AsyncLogger gives you more CPU time back on your hot path.
One caveat: if you need accurate caller location info (%class, %method, %line), AsyncLogger makes it more expensive, not less, because the stack walk has to happen at call time before the calling stack frame is gone. This is why includeLocation="false" is strongly recommended with AsyncLogger.
# Why each potential escape hatch fails
Shutdown hook — Log4j2 registers one that calls LogManager.shutdown(), which attempts to drain the queue. This works for clean shutdowns (SIGTERM, System.exit()). For OOM it's unreliable because:
</br>

* The shutdown hook thread itself needs stack frames and heap to run
* The background thread needs memory to format messages (PatternLayout → String allocates)
* If the OOM was severe enough to kill the JVM's internal threads, no hooks run at all
* If GC overhead limit was exceeded, the JVM may abort before hooks are invoked
</br>

**Uncaught exception handler** — same problem. The handler runs on the thread that threw OutOfMemoryError, which already has no memory to work with.
**Garbage-free AsyncLogger** — pre-allocates ring buffer slots so the queue itself doesn't need allocation, but formatting and I/O still do. You can't get to zero allocation end-to-end with a file appender.
**The background thread dying** — if the OOM is thrown on the Log4j background thread itself (while formatting or writing), it dies silently. The queue accumulates and nothing drains it. This is a real scenario under sustained memory pressure.

# Replicate slow file reads
`brew install pv`

`mkfifo /tmp/log_pipe # Create the named pipe`

`
pv -L 10k /tmp/log_pipe # In one terminal: drain the pipe at 10KB/s into a real file 
`

`
pv -L 10  /tmp/log_pipe >> logs/logus.log &   # 10 bytes/sec
`

# Running with limited memory space:
`./mvnw spring-boot:run -Dspring-boot.run.jvmArguments="-Xms32m -Xmx32m"`

`cat logs/logus.log | grep 'Ring buffer'`

`cat logs/logus.log | grep 'heap'`


# Achieved 2 scenarios of OOP:
Log throwing OOM when throttled down file writings to 1b

`
2026-05-10 21:54:26.926 [scheduling-1] ERROR org.springframework.scheduling.support.TaskUtils$LoggingErrorHandler - Unexpected error occurred in scheduled task
java.lang.OutOfMemoryError: Java heap space
	at io.micrometer.core.instrument.internal.DefaultLongTaskTimer.start(DefaultLongTaskTimer.java:102)
`

OomService when allocating memory (can happen both in parallel)

`
2026-05-10 21:54:26.968 [restartedMain] ERROR org.springframework.boot.SpringApplication - Application run failed
java.lang.OutOfMemoryError: Java heap space
	at java.base/java.util.Arrays.copyOf(Arrays.java:3513)
`