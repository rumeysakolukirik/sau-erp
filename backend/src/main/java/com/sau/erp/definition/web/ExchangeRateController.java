package com.sau.erp.definition.web;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.security.Roles;
import com.sau.erp.definition.dto.ExchangeRateDto;
import com.sau.erp.definition.service.ExchangeRateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/definitions/exchange-rates")
@PreAuthorize(Roles.ANY_APP_ROLE)
@Tag(name = "Tanımlar")
public class ExchangeRateController {

    private final ExchangeRateService service;

    public ExchangeRateController(ExchangeRateService service) {
        this.service = service;
    }

    @GetMapping("/suggestion")
    @Operation(summary = "Belge tarihine göre döviz kuru öner",
            description = "Belge tarihinden önce açıklanan son TCMB döviz alış kuru. Uygun kur yoksa data alanı gelmez.")
    public ApiResponse<ExchangeRateDto> suggest(@RequestParam String currency,
                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResponse.ok(service.suggest(currency, date).orElse(null));
    }
}
