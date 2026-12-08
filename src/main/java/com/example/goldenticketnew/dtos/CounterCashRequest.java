package com.example.goldenticketnew.dtos;

import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Positive;
import javax.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public record CounterCashRequest(
        @NotNull @Positive Integer scheduleId,
        @NotEmpty @Size(max = 10) List<@NotNull @Positive Integer> listSeatIds,
        @Size(max = 15) String customerUsername,
        @NotNull @Positive Long expectedAmount,
        @NotNull UUID requestId
) {}
