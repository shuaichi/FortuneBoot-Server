package com.fortuneboot.strategy.bill.impl;

import com.fortuneboot.common.core.dto.ResponseDTO;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.bo.fortune.ApplicationScopeBo;
import com.fortuneboot.domain.command.fortune.FortuneBillAddCommand;
import com.fortuneboot.factory.fortune.model.FortuneBillModel;
import com.fortuneboot.rest.fortune.FortuneBillRest;
import com.fortuneboot.service.fortune.importer.FortuneBillImportService;
import com.fortuneboot.service.fortune.FortuneBillService;
import com.fortuneboot.strategy.bill.BillStrategyContext;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class TransferBillStrategyTest {

    @Test
    void confirmBalanceShouldRejectSameAccountTransfer() {
        TransferBillStrategy strategy = new TransferBillStrategy(new ApplicationScopeBo());
        FortuneBillModel billModel = Mockito.mock(FortuneBillModel.class);
        when(billModel.getConfirm()).thenReturn(Boolean.TRUE);
        when(billModel.getAccountId()).thenReturn(10L);
        when(billModel.getToAccountId()).thenReturn(10L);

        BillStrategyContext context = new BillStrategyContext();
        context.setBillModel(billModel);

        ApiException ex = assertThrows(ApiException.class, () -> strategy.confirmBalance(context));
        assertEquals(ErrorCode.Business.BILL_TRANSFER_PARAMETER_ERROR, ex.getErrorCode());
    }

    @Test
    void convertRateShouldRejectSameAccountTransferEvenWhenUnconfirmed() {
        TransferBillStrategy strategy = new TransferBillStrategy(new ApplicationScopeBo());
        FortuneBillModel billModel = Mockito.mock(FortuneBillModel.class);
        when(billModel.getConfirm()).thenReturn(Boolean.FALSE);
        when(billModel.getAccountId()).thenReturn(10L);
        when(billModel.getToAccountId()).thenReturn(10L);

        BillStrategyContext context = new BillStrategyContext();
        context.setBillModel(billModel);

        ApiException ex = assertThrows(ApiException.class, () -> strategy.convertRate(context));
        assertEquals(ErrorCode.Business.BILL_TRANSFER_PARAMETER_ERROR, ex.getErrorCode());
    }

    @Test
    void addBillRestShouldReturnCreatedBillId() {
        FortuneBillService billService = Mockito.mock(FortuneBillService.class);
        FortuneBillImportService importService = Mockito.mock(FortuneBillImportService.class);
        when(billService.add(any(FortuneBillAddCommand.class))).thenReturn(12345L);

        FortuneBillRest rest = new FortuneBillRest(billService, importService);
        ResponseDTO<Long> response = rest.add(new FortuneBillAddCommand(), null);

        assertEquals(12345L, response.getData());
    }
}
