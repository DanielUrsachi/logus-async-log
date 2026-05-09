package com.el.logus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class OomService {
    private static final Logger LOG = LoggerFactory.getLogger(OomService.class);

    public void trigger() {
        LOG.info("OomService: starting memory allocation");
        List<byte[]> sink = new ArrayList<>();
        int iteration = 0;
        while (true) {
            sink.add(new byte[1024 * 1024]); // 1 MB per iteration
            iteration++;
            LOG.info("OomService: allocated {} MB", iteration);
        }
    }
}
