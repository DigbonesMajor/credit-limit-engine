package com.limitguard.limit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class LimitService {

    private final CreditLimitRepository limits;

    LimitService(CreditLimitRepository limits) {
        this.limits = limits;
    }

    LimitDetails get(long id) {
        return limits.findDetails(id).orElseThrow(() -> new LimitNotFoundException(id));
    }

    @Transactional
    LimitDetails changeAmount(long id, long amount) {
        limits.changeAmount(id, amount);
        return get(id);
    }
}
