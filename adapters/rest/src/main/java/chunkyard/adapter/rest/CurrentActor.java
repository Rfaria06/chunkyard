package chunkyard.adapter.rest;

import jakarta.enterprise.context.RequestScoped;

import chunkyard.core.account.Actor;
import io.quarkus.security.UnauthorizedException;
import io.quarkus.security.identity.SecurityIdentity;

@RequestScoped
class CurrentActor {

    private final SecurityIdentity identity;

    CurrentActor(SecurityIdentity identity) {
        this.identity = identity;
    }

    Actor get() {
        if (identity.isAnonymous()) {
            throw new UnauthorizedException();
        }
        return identity.getAttribute(Actor.class.getName());
    }
}
