package com.example.goldenticketnew.service.payment;

import com.example.goldenticketnew.dtos.BookingFoodItemDto;
import com.example.goldenticketnew.dtos.BookingRequestDto;
import com.example.goldenticketnew.enums.BillStatus;
import com.example.goldenticketnew.enums.ResponseCode;
import com.example.goldenticketnew.exception.BadRequestException;
import com.example.goldenticketnew.exception.InternalException;
import com.example.goldenticketnew.model.Bill;
import com.example.goldenticketnew.model.CheckoutPayment;
import com.example.goldenticketnew.model.FoodItem;
import com.example.goldenticketnew.model.Schedule;
import com.example.goldenticketnew.model.Seat;
import com.example.goldenticketnew.model.Ticket;
import com.example.goldenticketnew.repository.*;
import com.example.goldenticketnew.service.bill.IBillService;
import com.example.goldenticketnew.service.pricing.PriceCalculationService;
import com.example.goldenticketnew.service.seat.SeatRealtimeManager;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CheckoutService {
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter EXTERNAL_DATE = DateTimeFormatter.ofPattern("yyMMdd");
    private static final int VALIDITY_SECONDS = 600;
    private static final String ZALOPAY_REF_PREFIX = "ZLP:";

    private final CheckoutPaymentRepository checkouts;
    private final IScheduleRepository schedules;
    private final IBillRepository bills;
    private final IFoodItemRepository foods;
    private final ISeatRepository seats;
    private final TicketRepository tickets;
    private final IBillService billService;
    private final PriceCalculationService prices;
    private final SeatRealtimeManager seatLocks;
    private final ZaloPayGateway gateway;
    private final ObjectMapper json;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Launch start(long userId, Request request, String origin) {
        Bill source = request.billId() == null ? null : ownedWaitingBill(userId, request.billId());
        int scheduleId = source == null ? requireSchedule(request.scheduleId()) : scheduleOf(source);
        Set<Integer> seatIds = source == null ? seatIds(request.listSeatIds()) : seatsOf(source);
        Schedule schedule = lockSchedule(scheduleId);
        if (schedule.hasStartedAt(LocalDateTime.now())) {
            throw new InternalException(ResponseCode.SCHEDULE_ALREADY_STARTED);
        }

        List<BookingFoodItemDto> requestedFoods = source == null ? normalizeFoods(request.foods()) : List.of();
        String storedFoods = encodeFoods(requestedFoods);
        List<Seat> available = availableSeats(schedule, seatIds);
        long amount = source == null ? quote(schedule, available, requestedFoods) : Math.round(source.getPrice());
        LocalDateTime now = LocalDateTime.now();
        List<CheckoutPayment> active = checkouts.findReservations(scheduleId, seatIds, now);
        if (!active.isEmpty()) {
            if (active.size() == 1) {
                CheckoutPayment previous = active.get(0);
                if (previous.getUserId() == userId && Objects.equals(previous.getSourceBillId(), request.billId())
                        && previous.getSeatIds().equals(seatIds) && previous.getFoods().equals(storedFoods)
                        && previous.getAmount() == amount) {
                    return new Launch(previous.getId(), previous.getUrl());
                }
            }
            throw new InternalException(ResponseCode.BOOKING_SEAT_EXIST);
        }

        int holder = Math.toIntExact(userId);
        List<Integer> preserved = new ArrayList<>();
        for (int seatId : seatIds) {
            Integer alreadyHolding = seatLocks.getHoldingUserId(scheduleId, seatId);
            if (alreadyHolding != null && alreadyHolding != holder) {
                throw new InternalException(ResponseCode.BOOKING_SEAT_EXIST);
            }
            if (alreadyHolding != null) {
                preserved.add(seatId);
            }
        }

        String reference = LocalDateTime.now(VIETNAM).format(EXTERNAL_DATE) + "_"
                + UUID.randomUUID().toString().replace("-", "");
        String url = gateway.create(reference, amount, VALIDITY_SECONDS, origin);
        if (!seatLocks.holdSeats(scheduleId, seatIds, holder, null, 12, false).isEmpty()) {
            throw new InternalException(ResponseCode.BOOKING_SEAT_EXIST);
        }
        try {
            CheckoutPayment payment = new CheckoutPayment();
            payment.setId(reference);
            payment.setUserId(userId);
            payment.setScheduleId(scheduleId);
            payment.setSourceBillId(request.billId());
            payment.getSeatIds().addAll(seatIds);
            payment.setFoods(storedFoods);
            payment.setAmount(amount);
            // Để một khoảng ngắn cho cổng xác nhận đơn gần thời điểm hết hạn.
            payment.setExpiresAt(now.plusSeconds(VALIDITY_SECONDS + 60));
            payment.setUrl(url);
            checkouts.saveAndFlush(payment);
        } catch (RuntimeException e) {
            seatIds.stream().filter(seatId -> !preserved.contains(seatId))
                    .forEach(seatId -> seatLocks.releaseSeat(scheduleId, seatId, holder));
            throw e;
        }
        return new Launch(reference, url);
    }

    @Transactional
    public Result confirm(long userId, String reference) {
        CheckoutPayment payment = checkouts.lockOwned(reference, userId)
                .orElseThrow(() -> new AccessDeniedException("Không tìm thấy đơn thanh toán của bạn."));
        if (payment.getResultBillId() != null) {
            return paidResult(payment);
        }
        if (payment.isExpired()) {
            return new Result("EXPIRED", payment.getScheduleId(), null, null);
        }

        ZaloPayGateway.PaymentStatus status = gateway.query(payment.getId());
        if (status.expired()) {
            payment.setExpired(true);
            release(payment);
            return new Result("EXPIRED", payment.getScheduleId(), null, null);
        }
        if (!status.paid()) {
            return new Result("PENDING", payment.getScheduleId(), null, payment.getUrl());
        }
        if (status.amount() != payment.getAmount() || !status.transactionId().matches("[0-9]{1,20}")) {
            throw new InternalException(ResponseCode.PAYMENT_INVALID);
        }

        String paymentRef = ZALOPAY_REF_PREFIX + status.transactionId();
        int billId;
        if (payment.getSourceBillId() == null) {
            BookingRequestDto booking = new BookingRequestDto();
            booking.setUserId(userId);
            booking.setScheduleId(payment.getScheduleId());
            booking.setListSeatIds(new ArrayList<>(payment.getSeatIds()));
            booking.setFoods(decodeFoods(payment.getFoods()));
            billId = billService.createPaidBill(booking, payment.getAmount(), paymentRef, payment.getId()).getId();
        } else {
            Schedule schedule = lockSchedule(payment.getScheduleId());
            Bill bill = ownedWaitingBill(userId, payment.getSourceBillId());
            if (scheduleOf(bill) != payment.getScheduleId() || !seatsOf(bill).equals(payment.getSeatIds())
                    || Math.round(bill.getPrice()) != payment.getAmount()) {
                throw new InternalException(ResponseCode.PAYMENT_INVALID);
            }
            availableSeats(schedule, payment.getSeatIds());
            bill.setStatus(BillStatus.SUCCESS);
            bill.setPaymentRef(paymentRef);
            billId = bills.saveAndFlush(bill).getId();
        }

        payment.setResultBillId(billId);
        release(payment);
        return paidResult(payment);
    }

    private Schedule lockSchedule(int scheduleId) {
        return schedules.lockForBooking(scheduleId)
                .orElseThrow(() -> new InternalException(ResponseCode.SCHEDULE_NOT_FOUND));
    }

    private Bill ownedWaitingBill(long userId, int billId) {
        Bill bill = bills.findById(billId).orElseThrow(() -> new InternalException(ResponseCode.BILL_NOT_FOUND));
        if (!Objects.equals(bill.getUser().getId(), userId)) {
            throw new AccessDeniedException("Hóa đơn không thuộc tài khoản đang đăng nhập.");
        }
        if (bill.getStatus() != BillStatus.WAITING_PAYMENT || bill.getPrice() == null || bill.getPrice() <= 0) {
            throw new BadRequestException("Hóa đơn không còn ở trạng thái chờ thanh toán.");
        }
        return bill;
    }

    private int scheduleOf(Bill bill) {
        Set<Integer> scheduleIds = bill.getTickets().stream().map(t -> t.getSchedule().getId()).collect(Collectors.toSet());
        if (scheduleIds.size() != 1) {
            throw new BadRequestException("Hóa đơn cần có vé thuộc cùng một suất chiếu.");
        }
        return scheduleIds.iterator().next();
    }

    private Set<Integer> seatsOf(Bill bill) {
        return seatIds(bill.getTickets().stream().map(t -> t.getSeat().getId()).collect(Collectors.toList()));
    }

    private int requireSchedule(Integer id) {
        if (id == null || id <= 0) {
            throw new BadRequestException("Vui lòng chọn suất chiếu.");
        }
        return id;
    }

    private Set<Integer> seatIds(List<Integer> ids) {
        if (ids == null || ids.isEmpty() || ids.stream().anyMatch(id -> id == null || id <= 0)
                || ids.size() > 10 || new TreeSet<>(ids).size() != ids.size()) {
            throw new BadRequestException("Vui lòng chọn từ 1 đến 10 ghế khác nhau.");
        }
        return new TreeSet<>(ids);
    }

    private List<Seat> availableSeats(Schedule schedule, Set<Integer> seatIds) {
        List<Seat> result = seats.findAllById(seatIds);
        if (result.size() != seatIds.size()
                || result.stream().anyMatch(seat -> seat.getRoom().getId() != schedule.getRoom().getId())) {
            throw new BadRequestException("Ghế không thuộc phòng của suất chiếu.");
        }
        boolean sold = tickets.findTicketsBySchedule_IdAndSeat_IdIn(schedule.getId(), seatIds).stream()
                .anyMatch(ticket -> ticket.getBill() != null
                        && ticket.getBill().getStatus() == BillStatus.SUCCESS);
        if (sold) {
            throw new InternalException(ResponseCode.BOOKING_SEAT_EXIST);
        }
        return result;
    }

    private List<BookingFoodItemDto> normalizeFoods(List<BookingFoodItemDto> items) {
        if (items == null) {
            return List.of();
        }
        if (items.stream().anyMatch(item -> item == null || item.getFoodId() == null || item.getQuantity() == null
                || item.getFoodId() <= 0 || item.getQuantity() <= 0)
                || items.stream().map(BookingFoodItemDto::getFoodId).distinct().count() != items.size()) {
            throw new BadRequestException("Danh sách bắp nước không hợp lệ.");
        }
        return items.stream().sorted(Comparator.comparing(BookingFoodItemDto::getFoodId))
                .map(item -> new BookingFoodItemDto(item.getFoodId(), item.getQuantity(), null))
                .collect(Collectors.toList());
    }

    private long quote(Schedule schedule, List<Seat> available, List<BookingFoodItemDto> items) {
        double total = available.stream().mapToDouble(seat -> prices.calculateSeatPrice(schedule, seat)).sum();
        for (BookingFoodItemDto item : items) {
            FoodItem food = foods.findById(item.getFoodId())
                    .orElseThrow(() -> new BadRequestException("Món bắp nước đã chọn không còn tồn tại."));
            total += Objects.requireNonNullElse(food.getPrice(), 0.0) * item.getQuantity();
        }
        long amount = Math.round(total);
        if (amount <= 0) {
            throw new BadRequestException("Số tiền thanh toán không hợp lệ.");
        }
        return amount;
    }

    private String encodeFoods(List<BookingFoodItemDto> items) {
        try {
            return json.writeValueAsString(items);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Không thể lưu danh sách bắp nước.", e);
        }
    }

    private List<BookingFoodItemDto> decodeFoods(String storedFoods) {
        try {
            return json.readValue(storedFoods, new TypeReference<>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Không thể đọc danh sách bắp nước.", e);
        }
    }

    private void release(CheckoutPayment payment) {
        int holder = Math.toIntExact(payment.getUserId());
        payment.getSeatIds().forEach(seatId -> seatLocks.releaseSeat(payment.getScheduleId(), seatId, holder));
    }

    private Result paidResult(CheckoutPayment payment) {
        return new Result("PAID", payment.getScheduleId(), payment.getResultBillId(), null);
    }

    public record Request(Integer scheduleId, Integer billId, List<Integer> listSeatIds, List<BookingFoodItemDto> foods) {}
    public record Launch(String orderId, String url) {}
    public record Result(String status, int scheduleId, Integer billId, String url) {}
}
