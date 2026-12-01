package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.identity.TokenCreators;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TokenCreatorLookup implements TokenCreators {

    private final ApiTokenRepository tokens;

    public TokenCreatorLookup(ApiTokenRepository tokens) {
        this.tokens = tokens;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> creatorOf(UUID organizationId, UUID tokenId) {
        if (tokenId == null || tokenId.version() != 8) {
            return Optional.empty();
        }
        return tokens.findByIdAndOrganizationId(tokenId, organizationId)
                .map(token -> token.view().createdBy());
    }
}
