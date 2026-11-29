package com.shubham.tinylink.services;

import com.shubham.tinylink.models.RateLimitData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
@RequiredArgsConstructor
public class RateLimitService {

    private static final String REDIS_KEY_PREFIX = "ratelimit:";
    private final RedisTemplate<String, Object> redisTemplate;
    private final ConcurrentHashMap<String, RateLimitData> rateLimitData = new ConcurrentHashMap<>();
    @Value("${tinylink.rate-limit.requests-per-minute}")
    private int requestsPerMinute;
    @Value("${tinylink.rate-limit.requests-per-hour}")
    private int requestsPerHour;

    public boolean isAllowed(String clientIp) {
        String redisKey = REDIS_KEY_PREFIX + clientIp;
        LocalDateTime now = LocalDateTime.now();
        RateLimitData data = getRateLimitDataFromRedis(redisKey);

        if (data == null) {
            data = rateLimitData.computeIfAbsent(clientIp, k -> RateLimitData
                    .builder()
                    .minuteCount(0)
                    .hourCount(0)
                    .minuteWindowStart(now)
                    .hourWindowStart(now)
                    .build());
        }

        if (isWithinInMinuteWindow(data, now)) {
            if (data.getMinuteCount() >= requestsPerMinute) {
                log.warn("Minute limit exceeded for {}", clientIp);
                return false;
            }
        } else {
            data.setMinuteCount(0);
            data.setMinuteWindowStart(now);
        }

        if (isWithinInHourWindow(data, now)) {
            if (data.getHourCount() >= requestsPerHour) {
                log.warn("Hour limit exceeded for {}", clientIp);
                return false;
            }
        } else {
            data.setHourCount(0);
            data.setHourWindowStart(now);
        }

        data.setMinuteCount(data.getMinuteCount() + 1);
        data.setHourCount(data.getHourCount() + 1);

        saveRateLimitDataToRedis(redisKey, data);

        return true;
    }

    private boolean isWithinInHourWindow(RateLimitData data, LocalDateTime now) {
        return data.getHourWindowStart() != null && ChronoUnit.HOURS.between(
                data.getHourWindowStart(), now
        ) < 1;
    }

    private boolean isWithinInMinuteWindow(RateLimitData data, LocalDateTime now) {
        return data.getMinuteWindowStart() != null && ChronoUnit.MINUTES.between(
                data.getMinuteWindowStart(), now
        ) < 1;
    }

    private void saveRateLimitDataToRedis(String redisKey, RateLimitData data) {
        try {
            redisTemplate.opsForValue().set(redisKey, data, 1, TimeUnit.HOURS);
        } catch (Exception e) {
            log.warn("Failed to save Rate Limit data to Redis {}", e.getMessage());
        }
    }

    private RateLimitData getRateLimitDataFromRedis(String redisKey) {
        try {
            return (RateLimitData) redisTemplate.opsForValue().get(redisKey);
        } catch (Exception e) {
            log.warn("Failed to get rate limit data from Redis: {}", e.getMessage());
            return null;
        }
    }

    public int getRemainingRequests(String clientIp) {
        String redisKey = REDIS_KEY_PREFIX + clientIp;
        RateLimitData data = getRateLimitDataFromRedis(redisKey);
        if (data == null) {
            return requestsPerMinute;
        }

        LocalDateTime now = LocalDateTime.now();
        if (!isWithinInMinuteWindow(data, now)) {
            return requestsPerMinute;
        }

        return Math.max(0, requestsPerMinute - data.getMinuteCount());
    }

    public long getTimeUntilReset(String clientIp) {
        String redisKey = REDIS_KEY_PREFIX + clientIp;
        RateLimitData data = getRateLimitDataFromRedis(redisKey);
        if (data == null) {
            return 0;
        }

        LocalDateTime now = LocalDateTime.now();
        if (data.getMinuteCount() >= requestsPerMinute) {
            LocalDateTime nextMinute = data.getMinuteWindowStart().plusMinutes(1);
            return ChronoUnit.SECONDS.between(now, nextMinute);
        }

        if (data.getHourCount() >= requestsPerHour) {
            LocalDateTime nextHour = data.getHourWindowStart().plusHours(1);
            return ChronoUnit.SECONDS.between(now, nextHour);
        }
        return 0;
    }
}
