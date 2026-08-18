package com.apartmentledger.auth.service;

import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Apartment code generation service.
 * Uses SELECT FOR UPDATE on societies.last_apt_code_seq for atomic sequence generation.
 * Format: {3-letter prefix}{6-digit zero-padded sequence} e.g., GRE000042
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AptCodeService {

    private final SocietyRepository societyRepository;

    /**
     * Derive the 3-letter prefix from a society name.
     * Strip non-alpha chars, take first 3 uppercase, pad with 'X' if < 3.
     */
    public String derivePrefix(String societyName) {
        String alphaOnly = societyName.replaceAll("[^a-zA-Z]", "").toUpperCase();
        if (alphaOnly.length() >= 3) {
            return alphaOnly.substring(0, 3);
        }
        // Pad with 'X' if less than 3 alpha characters
        return (alphaOnly + "XXX").substring(0, 3);
    }

    /**
     * Generate the next apartment code for a society.
     * MUST be called within a transaction — uses pessimistic locking.
     *
     * @param societyId the society UUID
     * @return the next apartment code (e.g., "GRE000042")
     */
    @Transactional
    public String generateNextAptCode(UUID societyId) {
        Society society = societyRepository.findByIdForUpdate(societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Society not found: " + societyId));

        long nextSeq = society.getLastAptCodeSeq() + 1;
        society.setLastAptCodeSeq(nextSeq);
        societyRepository.save(society);

        String code = society.getAptCodePrefix() + String.format("%06d", nextSeq);
        log.info("Generated apt code {} for society {}", code, societyId);

        return code;
    }
}
