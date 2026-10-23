package br.com.lifeflow.account;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "account")
public class Account extends UserOwnedEntity {

    @Column(nullable = false, length = 80)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountType type;

    @Column(length = 80)
    private String institution;

    @Column(name = "opening_balance", nullable = false, precision = 15, scale = 2)
    private BigDecimal openingBalance;

    @Column(name = "opening_date", nullable = false)
    private LocalDate openingDate;

    @Column(nullable = false)
    private boolean archived;

    protected Account() { }

    public Account(UUID userId, String name, AccountType type, String institution, BigDecimal openingBalance, LocalDate openingDate) {
        super(userId);
        update(name, type, institution, openingBalance, openingDate);
    }

    public void update(String name, AccountType type, String institution, BigDecimal openingBalance, LocalDate openingDate) {
        this.name = name;
        this.type = type;
        this.institution = institution;
        this.openingBalance = openingBalance;
        this.openingDate = openingDate;
    }

    public String getName() { return name; }
    public AccountType getType() { return type; }
    public String getInstitution() { return institution; }
    public BigDecimal getOpeningBalance() { return openingBalance; }
    public LocalDate getOpeningDate() { return openingDate; }
    public boolean isArchived() { return archived; }
    public void setArchived(boolean archived) { this.archived = archived; }
}
