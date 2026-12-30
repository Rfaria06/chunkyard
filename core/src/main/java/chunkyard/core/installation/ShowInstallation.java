package chunkyard.core.installation;

import java.util.Optional;
import java.util.OptionalInt;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.backup.BackupVault;
import chunkyard.core.mod.Source;
import chunkyard.core.mod.port.SourceKeys;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerRuntime;

@UseCase
public final class ShowInstallation {

    private final InstallationDetails details;
    private final ServerRuntime runtime;
    private final ServerFolders folders;
    private final BackupVault backups;
    private final SourceKeys keys;

    public ShowInstallation(InstallationDetails details, ServerRuntime runtime, ServerFolders folders, BackupVault backups,
            SourceKeys keys) {
        this.details = details;
        this.runtime = runtime;
        this.folders = folders;
        this.backups = backups;
        this.keys = keys;
    }

    public InstallationDetails show(Actor actor) {
        actor.requireAdmin();
        return details;
    }

    /** For somebody who has just set it up and wants to know whether something is missing. */
    public Readiness check(Actor actor) {
        actor.requireAdmin();
        Optional<ErrorCode> problem = Optional.empty();
        OptionalInt memory = OptionalInt.empty();
        try {
            memory = OptionalInt.of(runtime.memory());
        } catch (ChunkyardException e) {
            problem = Optional.of(e.code());
        }
        return new Readiness(problem, memory, folders.freeSpace(), besideWorlds(), keys.find(Source.CURSEFORGE).isPresent());
    }

    private Optional<Boolean> besideWorlds() {
        try {
            return Optional.of(backups.place().besideWorlds());
        } catch (ChunkyardException e) {
            return Optional.empty();
        }
    }
}
