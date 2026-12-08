package com.example.goldenticketnew.service.bill;

import com.example.goldenticketnew.dtos.*;
import com.example.goldenticketnew.payload.dashboard.GetDashboardTransactionRequest;
import com.example.goldenticketnew.payload.dashboard.GetDashboardTransactionResponse;

import java.util.List;

import com.example.goldenticketnew.dtos.CheckTicketResponseDto;

public interface IBillService {
    BillDto sellCounterCash(long operatorId, CounterCashRequest request);
    CheckTicketResponseDto checkTicket(String codeOrId);
    BillDetailDto confirmCheckIn(Integer billId);
    BillDto createNewBill(BookingRequestDto bookingRequestDTO);
    BillDto createPaidBill(BookingRequestDto bookingRequestDTO, long amount, String paymentRef, String checkoutId);

    void removeBill(DeleteBillTicketRequest request);

    BillDto payBill(Integer id);

    BillDetailDto getBillDetail(Integer id);

    BillDto bookingHandler(BookingRequestDto bookingRequestDTO);

    GetDashboardTransactionResponse getDashBoardTransaction(GetDashboardTransactionRequest request);

    List<TransactionReportSuccess> getTranS(String dateTime);

    List<UserReportDto> getUserDashBoard(GetDashboardTransactionRequest request);

    List<BillDto> getList(GetDashboardTransactionRequest request);
}
