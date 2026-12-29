package chunkyard.core.account;

import java.util.Set;

/** What the sign-in provider says about a person. Issuer and subject together never change, the rest can. */
public record ExternalIdentity(String issuer, String subject, String name, Set<String> groups) {

    public ExternalIdentity {
        groups = Set.copyOf(groups);
    }
}
