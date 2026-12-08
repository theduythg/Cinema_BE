package com.example.goldenticketnew.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import javax.persistence.*;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;

@Entity
@Table(name = "checkout_payment", indexes = @Index(columnList = "schedule_id,expires_at"))
@Getter
@Setter
@NoArgsConstructor
public class CheckoutPayment {
    @Id
    @Column(length = 40)
    private String id;

    @Column(nullable = false)
    private Long userId;

    @Column(name = "schedule_id", nullable = false)
    private Integer scheduleId;

    private Integer sourceBillId;
    private Integer resultBillId;

    @ElementCollection
    @CollectionTable(name = "checkout_payment_seat", joinColumns = @JoinColumn(name = "checkout_id"))
    @Column(name = "seat_id", nullable = false)
    private Set<Integer> seatIds = new LinkedHashSet<>();

    @Column(nullable = false, length = 4000)
    private String foods;

    @Column(nullable = false)
    private long amount;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(nullable = false, length = 2048)
    private String url;

    private boolean expired;
}
