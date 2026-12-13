package com.sau.erp.party.dto;

import com.sau.erp.party.domain.LegalType;
import com.sau.erp.party.domain.Party;
import com.sau.erp.party.domain.PartyRole;

public record PartySummaryDto(Long id, String code, String displayName, PartyRole partyRole, LegalType legalType,
                              String taxId, boolean eInvoiceRegistered, boolean active) {

    public static PartySummaryDto from(Party p) {
        return new PartySummaryDto(p.getId(), p.getCode(), p.displayName(), p.getPartyRole(), p.getLegalType(),
                p.getTaxId(), p.isEInvoiceRegistered(), p.isActive());
    }
}
