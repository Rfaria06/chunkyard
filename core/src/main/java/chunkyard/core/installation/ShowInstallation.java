package chunkyard.core.installation;

import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;

@UseCase
public final class ShowInstallation {

    private final InstallationDetails details;

    public ShowInstallation(InstallationDetails details) {
        this.details = details;
    }

    public InstallationDetails show(Actor actor) {
        actor.requireAdmin();
        return details;
    }
}
