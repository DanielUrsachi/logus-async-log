package com.el.logus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import static java.time.LocalTime.now;

@Service
public class GenService {
    private static final Logger LOG = LoggerFactory.getLogger(GenService.class);

    public void infiniteGeneration() {
        LOG.info("GenService: starting log generation");

        new Thread(() -> {
            while (true) {
                LOG.info("new log " + now());
            }
        }).start();
    }
}
