package com.el.logus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;

@Service
public class AppStartupRunner implements ApplicationRunner {
    private static final Logger LOG =
            LoggerFactory.getLogger(AppStartupRunner.class);

    private final OomService memoryEaterService;
    private final GenService logGenService;

    public AppStartupRunner(OomService memoryEaterService, GenService logGenService) {
        this.memoryEaterService = memoryEaterService;
        this.logGenService = logGenService;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        LOG.info("Application started");
        logGenService.infiniteGeneration();
        memoryEaterService.consumeMemory();
    }
}