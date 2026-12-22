package com.limitguard.decision;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/limit-checks")
class LimitCheckController {

    private final CreditAssessor assessor;

    LimitCheckController(CreditAssessor assessor) {
        this.assessor = assessor;
    }

    @PostMapping
    LimitCheckResponse check(@Valid @RequestBody CreditRequest request) {
        return LimitCheckResponse.of(request, assessor.assess(request).evaluation());
    }
}
