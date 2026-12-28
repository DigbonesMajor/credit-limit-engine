package com.limitguard.limit;

import com.limitguard.persistence.LockingTransaction;
import org.springframework.stereotype.Service;

@Service
class LimitService {

    private final CreditLimitRepository limits;

    LimitService(CreditLimitRepository limits) {
        this.limits = limits;
    }

    LimitDetails get(long id) {
        return limits.findDetails(id).orElseThrow(() -> new LimitNotFoundException(id));
    }

    @LockingTransaction
    LimitDetails changeAmount(long id, long amount) {
        limits.changeAmount(id, amount);
        return get(id);
    }
}
