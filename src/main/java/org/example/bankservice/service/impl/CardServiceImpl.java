package org.example.bankservice.service.impl;

import org.example.bankservice.dto.AccountResponseDTO;
import org.example.bankservice.dto.CardDTO;
import org.example.bankservice.dto.CardResponseDTO;
import org.example.bankservice.mapper.AccountMapper;
import org.example.bankservice.model.*;
import org.example.bankservice.repository.*;
import org.example.bankservice.security.JwtUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class CardServiceImpl {
    @Autowired
    private CardRepository cardRepository;
    @Autowired
    private AccountRepository accountRepository;
    @Autowired
    private BalanceRepository balanceRepository;
    @Autowired
    private TransactionRepository transactionRepository;
    @Autowired
    private AccountMapper accountMapper;
    @Autowired
    private UserLevelRepository userLevelRepository;
    @Autowired
    private JwtUtil jwtUtil;

    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "accounts_dto", allEntries = true),
            @CacheEvict(value = "accounts_all_dto", allEntries = true),
            @CacheEvict(value = "cards_dto", allEntries = true)
    })
    public CardResponseDTO create(CardDTO cardDTO, String token) {
        Long accountId ;

        if (cardDTO.getAccountId() != null) {
            accountId = cardDTO.getAccountId();
        } else {
            accountId = jwtUtil.extractAccountId(token);
        }
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new RuntimeException("Account not found"));
        int currentCards = cardRepository.countByAccount_AccountId(accountId);

        UserLevel userLevel = account.getUserLevel();

        if (userLevel.getCardLimit() != -1 && currentCards >= userLevel.getCardLimit()) {
            throw new RuntimeException("Đã đạt giới hạn số thẻ cho cấp độ này");
        }

        Card card = new Card();
        card.setAccount(account);
        card.setCardType(cardDTO.getCardType());
        card.setExpiryDate(cardDTO.getExpiryDate());
        card.setStatus(cardDTO.getStatus());
        card.setStatus(Card.Status.ACTIVE);
        String cardNumber = generateCardNumber();
        card.setCardNumber(cardNumber);

        Card saved = cardRepository.save(card);
        return mapToDTO(saved);
    }

    private String generateCardNumber() {
        String bin = "411111";
        String accountPart = String.format("%09d", new java.util.Random().nextInt(1_000_000_000));
        String partial = bin + accountPart;
        return partial + calculateLuhnCheckDigit(partial);
    }

    private int calculateLuhnCheckDigit(String number) {
        int sum = 0;
        boolean alternate = true;
        for (int i = number.length() - 1; i >= 0; i--) {
            int n = Character.getNumericValue(number.charAt(i));
            if (alternate) {
                n *= 2;
                if (n > 9) {
                    n = (n % 10) + 1;
                }
            }
            sum += n;
            alternate = !alternate;
        }
        return (10 - (sum % 10)) % 10;
    }

    public List<CardResponseDTO> getByAccountId(Long accountId){
        return cardRepository.findByAccount_AccountId(accountId)
                .stream()
                .map(this::mapToDTO)
                .toList();
    }

    public List<CardResponseDTO> getAllCard(){
        return cardRepository.findAll()
                .stream()
                .map(this::mapToDTO)
                .toList();
    }


    public CardResponseDTO getById(Long cardId) {
        Card card = cardRepository.findById(cardId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy thẻ"));
        return mapToDTO(card);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "accounts_dto", allEntries = true),
            @CacheEvict(value = "accounts_all_dto", allEntries = true),
            @CacheEvict(value = "cards_dto", allEntries = true)
    })
    public void deleteCard(Long cardId) {
        Card card = cardRepository.findById(cardId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy thẻ"));

        Balance balance = balanceRepository.findByAccount_AccountId(card.getAccount().getAccountId())
                .orElseThrow(() -> new RuntimeException("Không tìm thấy số dư cho account"));

        BigDecimal holdBalanceForCard = calculateCardHoldBalance(cardId);

        if (holdBalanceForCard.compareTo(BigDecimal.ZERO) > 0) {
            throw new RuntimeException("Không thể xóa thẻ vì có số dư đang chờ xử lý (" + holdBalanceForCard + ")");
        }

        cardRepository.delete(card);
    }

    public CardResponseDTO getByCardNumber(String cardNumber) {
        Card card = cardRepository.findByCardNumber(cardNumber)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy thẻ với số: " + cardNumber));
        return mapToDTO(card);
    }


    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "accounts_dto", allEntries = true),
            @CacheEvict(value = "accounts_all_dto", allEntries = true),
            @CacheEvict(value = "cards_dto", allEntries = true)
    })
    public CardResponseDTO updateStatus(Long cardId) {
        Card card = cardRepository.findById(cardId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy thẻ với id = " + cardId));

        if (card.getExpiryDate() != null && card.getExpiryDate().isBefore(java.time.LocalDate.now())) {
            if (card.getStatus() != Card.Status.INACTIVE) {
                card.setStatus(Card.Status.INACTIVE);
                cardRepository.save(card);
            }
            throw new RuntimeException("❌ Thẻ đã hết hạn, không thể kích hoạt lại.");
        }

        if (card.getStatus() == Card.Status.ACTIVE) {
            card.setStatus(Card.Status.INACTIVE);
        } else {
            card.setStatus(Card.Status.ACTIVE);
        }
        Card updated = cardRepository.save(card);
        return mapToDTO(updated);
    }

    private CardResponseDTO mapToDTO(Card card) {
        if (card.getExpiryDate() != null && card.getExpiryDate().isBefore(java.time.LocalDate.now())) {
            if (card.getStatus() == Card.Status.ACTIVE) {
                card.setStatus(Card.Status.INACTIVE);
                cardRepository.save(card);
            }
        }

        CardResponseDTO dto = new CardResponseDTO();
        dto.setCardId(card.getCardId());
        dto.setCardNumber(card.getCardNumber());
        dto.setCardType(card.getCardType().name());
        dto.setStatus(card.getStatus().name());
        dto.setExpiryDate(card.getExpiryDate());


        AccountResponseDTO accDto = accountMapper.toDto(card.getAccount());
        dto.setAccount(accDto);

        return dto;
    }

    private BigDecimal calculateCardHoldBalance(Long cardId) {

        List<Transaction> pendingTx = transactionRepository
                .findByFromCard_CardIdAndStatusIn(
                        cardId,
                        List.of(Transaction.TransactionStatus.PENDING,
                                Transaction.TransactionStatus.WAITING_APPROVAL)
                );

        return pendingTx.stream()
                .map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

}
