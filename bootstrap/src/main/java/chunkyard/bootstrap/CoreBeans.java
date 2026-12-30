package chunkyard.bootstrap;

import java.net.URI;
import java.time.InstantSource;

import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import chunkyard.core.account.AccessBook;
import chunkyard.core.account.ManageHelpers;
import chunkyard.core.account.SignIn;
import chunkyard.core.account.port.Accounts;
import chunkyard.core.account.port.Helpers;
import chunkyard.core.activity.Chronicle;
import chunkyard.core.activity.Diary;
import chunkyard.core.activity.ViewActivity;
import chunkyard.core.activity.port.Activities;
import chunkyard.core.backup.BackupVault;
import chunkyard.core.installation.InstallationDetails;
import chunkyard.core.installation.ShowInstallation;
import chunkyard.core.mod.port.SourceKeys;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerRuntime;

/** Builds the use cases, because the core itself knows nothing about dependency injection. */
class CoreBeans {

    @Produces
    @Singleton
    SignIn signIn(Accounts accounts, AccessBook access,
            @ConfigProperty(name = "chunkyard.admin-group", defaultValue = "chunkyard-admins") String adminGroup) {
        return new SignIn(accounts, access, adminGroup, InstantSource.system());
    }

    @Produces
    @Singleton
    AccessBook accessBook(Helpers helpers) {
        return new AccessBook(helpers);
    }

    @Produces
    @Singleton
    ManageHelpers manageHelpers(Accounts accounts, AccessBook access, ServerFleet fleet, Diary diary) {
        return new ManageHelpers(accounts, access, fleet, diary);
    }

    @Produces
    @Singleton
    Diary diary(Activities activities) {
        return new Diary(activities, InstantSource.system());
    }

    @Produces
    @Singleton
    Chronicle chronicle(Diary diary, ServerFleet fleet) {
        return new Chronicle(diary, fleet);
    }

    @Produces
    @Singleton
    ViewActivity viewActivity(Activities activities, Diary diary, AccessBook access) {
        return new ViewActivity(activities, diary, access);
    }

    @Produces
    @Singleton
    ShowInstallation showInstallation(@ConfigProperty(name = "quarkus.application.version") String version,
            @ConfigProperty(name = "quarkus.oidc.auth-server-url") URI signInProvider, ServerRuntime runtime,
            ServerFolders folders, BackupVault backups, SourceKeys keys) {
        return new ShowInstallation(new InstallationDetails(version, signInProvider.getHost()), runtime, folders, backups,
                keys);
    }
}
