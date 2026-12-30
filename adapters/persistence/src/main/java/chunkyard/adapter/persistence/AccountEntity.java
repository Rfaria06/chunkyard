package chunkyard.adapter.persistence;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import chunkyard.core.account.Account;
import chunkyard.core.account.AccountId;

@Entity
@Table(name = "account")
class AccountEntity {

    @Id
    UUID id;

    String issuer;

    String subject;

    String name;

    boolean admin;

    @Column(name = "first_seen")
    Instant firstSeen;

    @Column(name = "last_seen")
    Instant lastSeen;

    Account toAccount() {
        return new Account(new AccountId(id), issuer, subject, name, admin, lastSeen);
    }
}
