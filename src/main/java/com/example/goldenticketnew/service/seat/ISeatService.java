package com.example.goldenticketnew.service.seat;

import com.example.goldenticketnew.dtos.SeatDto;
import com.example.goldenticketnew.payload.seat.ConfigureRoomSeatsRequest;

import java.util.List;

public interface ISeatService {
    List<SeatDto> getSeatsByScheduleId(Integer scheduleId);
    List<SeatDto> getSeatsByRoomId(Integer roomId);
    List<String> holdSeats(int scheduleId, List<Integer> seatIds, int userId, String sessionId,
                           int minutes, boolean replaceSelection);
    void configureRoomSeats(ConfigureRoomSeatsRequest request);
}
