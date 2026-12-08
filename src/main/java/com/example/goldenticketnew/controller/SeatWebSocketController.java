package com.example.goldenticketnew.controller;

import com.example.goldenticketnew.dtos.SeatRealtimeMessage;
import com.example.goldenticketnew.exception.BadRequestException;
import com.example.goldenticketnew.exception.InternalException;
import com.example.goldenticketnew.security.UserPrincipal;
import com.example.goldenticketnew.service.seat.ISeatService;
import com.example.goldenticketnew.service.seat.SeatRealtimeManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;

import java.security.Principal;
import java.util.List;

@Controller
@RequiredArgsConstructor
@Slf4j
public class SeatWebSocketController {

    private final SimpMessagingTemplate messagingTemplate;
    private final SeatRealtimeManager realtimeManager;
    private final ISeatService seatService;

    /**
     * userId lấy từ phiên WebSocket đã xác thực JWT (xem WebSocketConfig), KHÔNG lấy từ payload.
     * Trước đây tin userId client gửi lên -> ai cũng có thể giữ/nhả ghế dưới danh nghĩa người khác.
     * Trả về null nếu phiên chưa đăng nhập.
     */
    private Integer authenticatedUserId(StompHeaderAccessor headerAccessor) {
        Principal principal = headerAccessor.getUser();
        if (principal instanceof Authentication
                && ((Authentication) principal).getPrincipal() instanceof UserPrincipal) {
            return Math.toIntExact(((UserPrincipal) ((Authentication) principal).getPrincipal()).getId());
        }
        return null;
    }

    @MessageMapping("/seats/register")
    public void registerSession(@Payload SeatRealtimeMessage message, StompHeaderAccessor headerAccessor) {
        Integer userId = authenticatedUserId(headerAccessor);
        String sessionId = headerAccessor.getSessionId();
        if (message.getScheduleId() != null && userId != null) {
            realtimeManager.registerSession(sessionId, message.getScheduleId(), userId);
            log.info("Registered WebSocket session {} for user {} in schedule {}", sessionId, userId, message.getScheduleId());
        }
    }

    @MessageMapping("/seats/select")
    public void selectSeat(@Payload SeatRealtimeMessage message, StompHeaderAccessor headerAccessor) {
        Integer userId = authenticatedUserId(headerAccessor);
        if (message.getScheduleId() == null || message.getSeatId() == null || userId == null) return;
        String sessionId = headerAccessor.getSessionId();
        message.setUserId(userId);

        try {
            if (!seatService.holdSeats(message.getScheduleId(), List.of(message.getSeatId()),
                    userId, sessionId, 5, false).isEmpty()) {
                return;
            }
            message.setType("HOLD");
            message.setIsOccupied(2); // 2: Đang giữ chỗ
            message.setHoldingSeatIds(realtimeManager.getHoldingSeatIds(message.getScheduleId()));
            log.info("User {} is HOLDING seat {} for schedule {}", userId, message.getSeatId(), message.getScheduleId());
            messagingTemplate.convertAndSend("/topic/seats/" + message.getScheduleId(), message);
        } catch (BadRequestException | InternalException e) {
            log.debug("Không thể giữ ghế qua WebSocket: {}", e.getMessage());
        }
    }

    @MessageMapping("/seats/unselect")
    public void unselectSeat(@Payload SeatRealtimeMessage message, StompHeaderAccessor headerAccessor) {
        Integer userId = authenticatedUserId(headerAccessor);
        if (message.getScheduleId() == null || message.getSeatId() == null || userId == null) return;
        message.setUserId(userId);

        realtimeManager.releaseSeat(message.getScheduleId(), message.getSeatId(), userId);
        message.setType("RELEASE");
        message.setIsOccupied(0); // 0: Trống
        message.setHoldingSeatIds(realtimeManager.getHoldingSeatIds(message.getScheduleId()));
        log.info("User {} RELEASED seat {} for schedule {}", userId, message.getSeatId(), message.getScheduleId());
        messagingTemplate.convertAndSend("/topic/seats/" + message.getScheduleId(), message);
    }

    @MessageMapping("/seats/release-all")
    public void releaseAllSeats(@Payload SeatRealtimeMessage message, StompHeaderAccessor headerAccessor) {
        Integer userId = authenticatedUserId(headerAccessor);
        if (message.getScheduleId() == null || userId == null) return;
        message.setUserId(userId);

        realtimeManager.releaseAllUserSeats(message.getScheduleId(), userId);
        message.setType("SYNC");
        message.setHoldingSeatIds(realtimeManager.getHoldingSeatIds(message.getScheduleId()));
        messagingTemplate.convertAndSend("/topic/seats/" + message.getScheduleId(), message);
    }
}
