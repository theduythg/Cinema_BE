package com.example.goldenticketnew.repository;

import com.example.goldenticketnew.dtos.ShowtimeDto;
import com.example.goldenticketnew.model.Schedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import javax.persistence.LockModeType;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

public interface IScheduleRepository extends JpaRepository<Schedule, Integer>, JpaSpecificationExecutor<Schedule> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Schedule s WHERE s.id = :scheduleId")
    Optional<Schedule> lockForBooking(@Param("scheduleId") int scheduleId);

    @Query("SELECT new com.example.goldenticketnew.dtos.ShowtimeDto(s.id, s.startDate, s.startTime," +
            " s.format, s.price, b.id, b.name, b.city, b.address, r.id, r.name, r.format, m.id, m.name, m.duration)" +
            " FROM Schedule s JOIN s.branch b JOIN s.room r JOIN s.movie m WHERE s.startDate = :date" +
            " AND (s.startDate > :today OR (s.startDate = :today AND s.startTime > :now))" +
            " AND (:movieId IS NULL OR m.id = :movieId) AND (:branchId IS NULL OR b.id = :branchId)" +
            " ORDER BY s.startTime, s.id")
    List<ShowtimeDto> findShowtimes(@Param("date") LocalDate date, @Param("today") LocalDate today,
            @Param("now") LocalTime now, @Param("movieId") Integer movieId, @Param("branchId") Integer branchId);

    @Query("SELECT DISTINCT s.startDate FROM Schedule s WHERE s.movie.id = :movieId" +
            " AND (s.startDate > :today OR (s.startDate = :today AND s.startTime > :now)) ORDER BY s.startDate")
    List<LocalDate> findUpcomingDates(@Param("movieId") Integer movieId, @Param("today") LocalDate today,
            @Param("now") LocalTime now);

    @Query("SELECT DISTINCT s.startTime FROM Schedule s WHERE s.movie.id=:movieId AND s.branch.id" +
            "= :branchId AND s.startDate=:startDate")
    List<LocalTime> getStartTimeByMovie_IdAndBranch_IdAndStartDate(@Param("movieId") Integer movieId
            , @Param("branchId") Integer branchId
            , @Param("startDate") LocalDate startDate);

    List<Schedule> getSchedulesByMovie_IdAndBranch_IdAndStartDateAndStartTimeAndRoom_Id(Integer movieId,Integer branchId
    , LocalDate startDate,LocalTime startTime,Integer roomId);

}