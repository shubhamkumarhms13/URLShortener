package com.shubham.tinylink.config;

import com.shubham.tinylink.services.UrlShortenerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class CleanupScheduler {

    private final UrlShortenerService urlShortenerService;

//    @Value("${tiny-link.cleanup.interval-minutes}")
//    private int cleanUpIntervalMinutes;

    @Scheduled(fixedRateString = "#{${tiny-link.cleanup.interval-minutes} * 60 * 1000}")
    public void cleanupExpiredUrls() {
        try {
            log.debug("Running during cleanup of expired URLs");
            urlShortenerService.cleanupExpiredUrls();
        } catch (Exception e) {
            log.error("Error during scheduled cleanup");
        }
    }
}
