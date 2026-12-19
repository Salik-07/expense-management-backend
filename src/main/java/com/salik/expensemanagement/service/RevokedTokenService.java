package com.salik.expensemanagement.service;

import com.salik.expensemanagement.model.RevokedToken;
import com.salik.expensemanagement.repository.RevokedTokenRepository;
import com.salik.expensemanagement.security.JwtService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Blocks logged-out access tokens until they expire (D16).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RevokedTokenService {

    private final RevokedTokenRepository revokedTokenRepository;
    private final JwtService jwtService;

    /**
     * Puts an access token on the blocked list: saves its id (jti) and its expiry time.
     * The token must already be valid; logout is only reached with a valid token.
     */
    public void revoke(String accessToken, String userId) {
        String jti = jwtService.extractTokenId(accessToken);
        revokedTokenRepository.save(new RevokedToken(jti, userId, jwtService.extractExpiration(accessToken)));
        log.debug("Access token revoked. userId={}", userId); // never the token
    }

    /**
     * True if the user logged out with the token that has this id. Called by JwtAuthenticationFilter
     * on every request with a token: a quick lookup by document id.
     */
    public boolean isRevoked(String jti) {
        return revokedTokenRepository.existsById(jti);
    }
}
