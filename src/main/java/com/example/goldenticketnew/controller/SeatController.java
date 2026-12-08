package com.example.goldenticketnew.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import com.example.goldenticketnew.dtos.SeatDto;
import com.example.goldenticketnew.dtos.SeatRealtimeMessage;
import com.example.goldenticketnew.payload.response.ResponseBase;
import com.example.goldenticketnew.security.CurrentUser;
import com.example.goldenticketnew.security.UserPrincipal;
import com.example.goldenticketnew.service.seat.ISeatService;
import com.example.goldenticketnew.service.seat.SeatRealtimeManager;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@CrossOrigin("*")
@RequestMapping("/api/seats")
@Tag(name = "Seat Controller", description = "Thao tác với Seat")
@RequiredArgsConstructor
@Slf4j
public class SeatController {

    private final ISeatService seatService;
    private final SeatRealtimeManager seatRealtimeManager;
    private final SimpMessagingTemplate messagingTemplate;

    @GetMapping
    public ResponseEntity<ResponseBase<List<SeatDto>>> getSeatsByScheduleId(@RequestParam Integer scheduleId){
        return ResponseEntity.ok(new ResponseBase<>(seatService.getSeatsByScheduleId(scheduleId)));
    }

    @GetMapping("/room/{roomId}")
    public ResponseEntity<ResponseBase<List<SeatDto>>> getSeatsByRoomId(@PathVariable Integer roomId){
        return ResponseEntity.ok(new ResponseBase<>(seatService.getSeatsByRoomId(roomId)));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/configure-room")
    public ResponseEntity<ResponseBase<String>> configureRoomSeats(@RequestBody com.example.goldenticketnew.payload.seat.ConfigureRoomSeatsRequest request){
        seatService.configureRoomSeats(request);
        return ResponseEntity.ok(new ResponseBase<>("Cấu hình sơ đồ ghế thành công!"));
    }

    @Data
    public static class HoldSeatsRequest {
        private Integer scheduleId;
        private List<Integer> seatIds;
        // Không còn được dùng để xác định người giữ ghế (lấy từ JWT) - giữ lại để client cũ gửi lên không lỗi
        private Integer userId;
    }

    @PostMapping("/hold-seats")
    public ResponseEntity<?> holdSeats(@CurrentUser UserPrincipal currentUser, @RequestBody HoldSeatsRequest request) {
        if (request.getScheduleId() == null || request.getSeatIds() == null || request.getSeatIds().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Dữ liệu không hợp lệ"));
        }

        Integer userId = Math.toIntExact(currentUser.getId());
        List<String> conflictSeatNames = seatService.holdSeats(request.getScheduleId(), request.getSeatIds(),
                userId, null, 5, true);

        if (!conflictSeatNames.isEmpty()) {
            return ResponseEntity.status(409).body(Map.of(
                    "success", false,
                    "message", "Ghế đã có người đặt trước",
                    "conflictSeats", conflictSeatNames
            ));
        }

        SeatRealtimeMessage msg = new SeatRealtimeMessage();
        msg.setScheduleId(request.getScheduleId());
        msg.setUserId(userId);
        msg.setType("HOLD_CHECKOUT");
        msg.setIsOccupied(2); // 2: Đã khóa (Đang giữ chỗ)
        msg.setHoldingSeatIds(seatRealtimeManager.getHoldingSeatIds(request.getScheduleId()));
        messagingTemplate.convertAndSend("/topic/seats/" + request.getScheduleId(), msg);

        log.info("User {} held checkout for seats {} in schedule {}", userId, request.getSeatIds(), request.getScheduleId());
        return ResponseEntity.ok(Map.of("success", true, "message", "Khóa ghế thành công"));
    }

    @PostMapping("/release-seats")
    public ResponseEntity<?> releaseSeats(@CurrentUser UserPrincipal currentUser, @RequestBody HoldSeatsRequest request) {
        if (request.getScheduleId() == null) {
            return ResponseEntity.badRequest().body(Map.of("success", false));
        }
        // Chỉ nhả được ghế do chính mình giữ
        Integer userId = Math.toIntExact(currentUser.getId());
        if (request.getSeatIds() != null && !request.getSeatIds().isEmpty()) {
            for (Integer seatId : request.getSeatIds()) {
                seatRealtimeManager.releaseSeat(request.getScheduleId(), seatId, userId);
            }
        } else {
            seatRealtimeManager.releaseAllUserSeats(request.getScheduleId(), userId);
        }

        SeatRealtimeMessage msg = new SeatRealtimeMessage();
        msg.setScheduleId(request.getScheduleId());
        msg.setUserId(userId);
        msg.setType("RELEASE_CHECKOUT");
        msg.setIsOccupied(0);
        msg.setHoldingSeatIds(seatRealtimeManager.getHoldingSeatIds(request.getScheduleId()));
        messagingTemplate.convertAndSend("/topic/seats/" + request.getScheduleId(), msg);

        return ResponseEntity.ok(Map.of("success", true));
    }
}