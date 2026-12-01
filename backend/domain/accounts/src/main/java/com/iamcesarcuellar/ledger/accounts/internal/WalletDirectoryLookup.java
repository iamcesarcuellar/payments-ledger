package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.WalletDirectory;
import com.iamcesarcuellar.ledger.accounts.WalletSummary;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WalletDirectoryLookup implements WalletDirectory {

    private final WalletRepository wallets;

    public WalletDirectoryLookup(WalletRepository wallets) {
        this.wallets = wallets;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WalletSummary> find(UUID organizationId, UUID walletId) {
        return wallets.find(organizationId, walletId).map(wallet -> summary(organizationId, wallet));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, WalletSummary> find(UUID organizationId, Collection<UUID> walletIds) {
        Map<UUID, WalletSummary> found = new HashMap<>();
        if (walletIds.isEmpty()) {
            return found;
        }
        for (WalletView wallet : wallets.findAll(organizationId, walletIds)) {
            found.put(wallet.id(), summary(organizationId, wallet));
        }
        return found;
    }

    private static WalletSummary summary(UUID organizationId, WalletView wallet) {
        return new WalletSummary(
                wallet.id(),
                organizationId,
                wallet.account().id(),
                wallet.account().code(),
                wallet.currency(),
                wallet.status(),
                wallet.holder().id(),
                wallet.holder().kind(),
                wallet.holder().name(),
                wallet.holder().document());
    }
}
