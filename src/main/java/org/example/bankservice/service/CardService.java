package org.example.bankservice.service;

import org.example.bankservice.dto.CardDTO;
import org.example.bankservice.dto.CardResponseDTO;

public interface CardService {
    CardResponseDTO create(CardDTO cardDTO, String token);

}
