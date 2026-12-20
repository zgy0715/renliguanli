package com.hrms.service;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录失败限流：同一用户名 + IP 在窗口期内连续失败达到上限后临时锁定。
 * 单机内存实现，足够当前模块化单体部署；多实例部署时可平滑替换为 Redis。
 */
@Service
public class LoginAttemptService {

    public static final int MAX_FAILURES = 5;
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private static final Duration LOCK_DURATION = Duration.ofMinutes(10);
    private static final int MAX_ENTRIES = 5000;

    private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();

    private record Attempt(int failures, Instant windowStart, Instant lockedUntil) {
    }

    public boolean isBlocked(String username, String ip) {
        Attempt attempt = attempts.get(key(username, ip));
        if (attempt == null || attempt.lockedUntil() == null) return false;
        if (Instant.now().isBefore(attempt.lockedUntil())) return true;
        attempts.remove(key(username, ip));
        return false;
    }

    public long retryAfterSeconds(String username, String ip) {
        Attempt attempt = attempts.get(key(username, ip));
        if (attempt == null || attempt.lockedUntil() == null) return 0;
        long seconds = Duration.between(Instant.now(), attempt.lockedUntil()).getSeconds();
        return Math.max(0, seconds);
    }

    public void onFailure(String username, String ip) {
        Instant now = Instant.now();
        if (attempts.size() > MAX_ENTRIES) cleanup(now);
        attempts.compute(key(username, ip), (k, old) -> {
            if (old == null || old.windowStart().plus(WINDOW).isBefore(now)) {
                return new Attempt(1, now, null);
            }
            int failures = old.failures() + 1;
            Instant lockedUntil = failures >= MAX_FAILURES ? now.plus(LOCK_DURATION) : null;
            return new Attempt(failures, old.windowStart(), lockedUntil);
        });
    }

    public void onSuccess(String username, String ip) {
        attempts.remove(key(username, ip));
    }

    private void cleanup(Instant now) {
        attempts.entrySet().removeIf(e -> {
            Attempt a = e.getValue();
            Instant deadline = a.lockedUntil() != null ? a.lockedUntil() : a.windowStart().plus(WINDOW);
            return deadline.isBefore(now);
        });
    }

    private String key(String username, String ip) {
        return (username == null ? "" : username.trim().toLowerCase(Locale.ROOT)) + "|" + (ip == null ? "" : ip);
    }
}
