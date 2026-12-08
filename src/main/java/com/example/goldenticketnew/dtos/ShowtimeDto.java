package com.example.goldenticketnew.dtos;

import java.time.LocalDate;
import java.time.LocalTime;

public record ShowtimeDto(int id, LocalDate startDate, LocalTime startTime, String format, double price,
                          Branch branch, Room room, Movie movie) {
    public ShowtimeDto(int id, LocalDate startDate, LocalTime startTime, String format, double price,
                       int branchId, String branchName, String city, String address,
                       int roomId, String roomName, String roomFormat, int movieId, String movieName, int duration) {
        this(id, startDate, startTime, format, price, new Branch(branchId, branchName, city, address),
                new Room(roomId, roomName, roomFormat), new Movie(movieId, movieName, duration));
    }

    public record Branch(int id, String name, String city, String address) {}
    public record Room(int id, String name, String format) {}
    public record Movie(int id, String name, int duration) {}
}
