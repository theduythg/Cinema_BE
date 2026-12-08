package com.example.goldenticketnew.repository;

import com.example.goldenticketnew.model.CheckoutPayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import javax.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CheckoutPaymentRepository extends JpaRepository<CheckoutPayment, String> {
    Optional<CheckoutPayment> findByIdAndUserId(String id, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from CheckoutPayment p where p.id = :id and p.userId = :userId")
    Optional<CheckoutPayment> lockOwned(@Param("id") String id, @Param("userId") Long userId);

    @Query("select distinct p from CheckoutPayment p join p.seatIds seatId"
            + " where p.scheduleId = :scheduleId and seatId in :seatIds and p.resultBillId is null"
            + " and p.expired = false and p.expiresAt > :now")
    List<CheckoutPayment> findReservations(@Param("scheduleId") int scheduleId,
                                           @Param("seatIds") Collection<Integer> seatIds,
                                           @Param("now") LocalDateTime now);

    @Query("select distinct seatId from CheckoutPayment p join p.seatIds seatId"
            + " where p.scheduleId = :scheduleId and p.resultBillId is null"
            + " and p.expired = false and p.expiresAt > :now")
    List<Integer> findReservedSeatIds(@Param("scheduleId") int scheduleId, @Param("now") LocalDateTime now);
}
