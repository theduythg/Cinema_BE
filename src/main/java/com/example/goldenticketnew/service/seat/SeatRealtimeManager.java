package com.example.goldenticketnew.service.seat;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class SeatRealtimeManager {

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class LockInfo {
        private Integer userId;
        private String sessionId;
        private LocalDateTime expireTime;

        public LockInfo(Integer userId, String sessionId, int expireMinutes) {
            this.userId = userId;
            this.sessionId = sessionId;
            this.expireTime = LocalDateTime.now().plusMinutes(expireMinutes);
        }

        public boolean isExpired() {
            return LocalDateTime.now().isAfter(expireTime);
        }
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class SessionDisconnectResult {
        private Integer scheduleId;
        private Integer userId;
        private Set<Integer> releasedSeatIds;
    }

    // scheduleId -> (seatId -> LockInfo)
    private final ConcurrentHashMap<Integer, ConcurrentHashMap<Integer, LockInfo>> scheduleLocks = new ConcurrentHashMap<>();

    // sessionId -> (scheduleId, userId)
    private final ConcurrentHashMap<String, Map.Entry<Integer, Integer>> sessionUserMap = new ConcurrentHashMap<>();

    public synchronized void registerSession(String sessionId, Integer scheduleId, Integer userId) {
        if (sessionId != null && scheduleId != null && userId != null) {
            sessionUserMap.put(sessionId, new AbstractMap.SimpleEntry<>(scheduleId, userId));
        }
    }

    public synchronized Set<Integer> holdSeats(Integer scheduleId, Collection<Integer> seatIds,
                                               Integer userId, String sessionId, int minutes,
                                               boolean replaceSelection) {
        ConcurrentHashMap<Integer, LockInfo> locks = scheduleLocks.computeIfAbsent(scheduleId,
                ignored -> new ConcurrentHashMap<>());
        Set<Integer> conflicts = new HashSet<>();
        for (Integer seatId : seatIds) {
            LockInfo current = locks.get(seatId);
            if (current != null && !current.isExpired() && !current.getUserId().equals(userId)) {
                conflicts.add(seatId);
            }
        }
        if (!conflicts.isEmpty()) {
            return conflicts;
        }

        // Chỉ thay lựa chọn cũ sau khi kiểm tra được toàn bộ nhóm ghế mới.
        if (replaceSelection) {
            locks.entrySet().removeIf(entry -> entry.getValue().getUserId().equals(userId)
                    && !seatIds.contains(entry.getKey()));
        }

        for (Integer seatId : seatIds) {
            LockInfo current = locks.get(seatId);
            // Giữ thời hạn thanh toán nếu sự kiện chọn ghế qua WebSocket đến trễ.
            if (sessionId != null && current != null && !current.isExpired() && current.getSessionId() == null) {
                continue;
            }
            locks.put(seatId, new LockInfo(userId, sessionId, minutes));
        }
        registerSession(sessionId, scheduleId, userId);
        return Collections.emptySet();
    }

    public synchronized void releaseSeat(Integer scheduleId, Integer seatId, Integer userId) {
        if (scheduleId == null || seatId == null) return;
        ConcurrentHashMap<Integer, LockInfo> locks = scheduleLocks.get(scheduleId);
        if (locks != null) {
            LockInfo info = locks.get(seatId);
            if (info != null && (userId == null || info.getUserId().equals(userId))) {
                locks.remove(seatId);
            }
        }
    }

    public synchronized void releaseAllUserSeats(Integer scheduleId, Integer userId) {
        if (scheduleId == null || userId == null) return;
        ConcurrentHashMap<Integer, LockInfo> locks = scheduleLocks.get(scheduleId);
        if (locks != null) {
            locks.entrySet().removeIf(entry -> entry.getValue().getUserId().equals(userId) || entry.getValue().isExpired());
        }
    }

    public synchronized SessionDisconnectResult handleSessionDisconnect(String sessionId) {
        if (sessionId == null) return null;
        Map.Entry<Integer, Integer> mapping = sessionUserMap.remove(sessionId);

        Integer targetScheduleId = mapping != null ? mapping.getKey() : null;
        Integer targetUserId = mapping != null ? mapping.getValue() : null;
        Set<Integer> releasedSeatIds = new HashSet<>();

        // Quét dọn dẹp các lock khớp với sessionId hoặc đã quá hạn
        for (Map.Entry<Integer, ConcurrentHashMap<Integer, LockInfo>> schedEntry : scheduleLocks.entrySet()) {
            ConcurrentHashMap<Integer, LockInfo> locks = schedEntry.getValue();
            if (locks != null) {
                locks.entrySet().removeIf(entry -> {
                    LockInfo info = entry.getValue();
                    // Chỉ nhả ghế do chính phiên WebSocket này giữ (hoặc đã hết hạn). Không nhả theo userId:
                    // ghế giữ để thanh toán (hold-seats / create_payment, sessionId = null) phải còn nguyên khi
                    // trang chọn ghế đóng kết nối lúc chuyển sang bước thanh toán, và đóng một tab không được
                    // nhả ghế đang chọn ở tab khác của cùng user.
                    boolean matchSession = sessionId.equals(info.getSessionId());
                    boolean isExpired = info.isExpired();

                    if (matchSession || isExpired) {
                        releasedSeatIds.add(entry.getKey());
                        return true;
                    }
                    return false;
                });
            }
        }

        return new SessionDisconnectResult(targetScheduleId, targetUserId, releasedSeatIds);
    }

    public synchronized List<Integer> getHoldingSeatIds(Integer scheduleId) {
        if (scheduleId == null) return Collections.emptyList();
        ConcurrentHashMap<Integer, LockInfo> locks = scheduleLocks.get(scheduleId);
        if (locks == null) return Collections.emptyList();

        // Dọn dẹp các lock đã hết hạn
        locks.entrySet().removeIf(entry -> entry.getValue().isExpired());

        return new ArrayList<>(locks.keySet());
    }

    public synchronized Integer getHoldingUserId(Integer scheduleId, Integer seatId) {
        if (scheduleId == null || seatId == null) return null;
        ConcurrentHashMap<Integer, LockInfo> locks = scheduleLocks.get(scheduleId);
        if (locks == null) return null;
        LockInfo info = locks.get(seatId);
        if (info != null && !info.isExpired()) {
            return info.getUserId();
        }
        return null;
    }
}