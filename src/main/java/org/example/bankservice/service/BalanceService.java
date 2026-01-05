package org.example.bankservice.service;

import org.example.bankservice.dto.BalanceDTO;

import java.math.BigDecimal;

public interface BalanceService {
    BalanceDTO getBalance(Long accountId);
    BalanceDTO deposit(Long accountId, BigDecimal amount, Long toCardId);
    BalanceDTO withdraw(Long accountId, BigDecimal amount, Long fromCardId);
}
