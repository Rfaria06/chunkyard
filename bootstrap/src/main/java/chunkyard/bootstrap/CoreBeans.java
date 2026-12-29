package chunkyard.bootstrap;

import java.net.URI;
import java.time.InstantSource;

import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import chunkyard.core.account.SignIn;
import chunkyard.core.account.port.Accounts;
import chunkyard.core.installation.InstallationDetails;
import chunkyard.core.installation.ShowInstallation;

/** Builds the use cases, because the core itself knows nothing about dependency injection. */
class CoreBeans {

    @Produces
    @Singleton
    SignIn signIn(Accounts accounts,
            @ConfigProperty(name = "chunkyard.admin-group", defaultValue = "chunkyard-admins") String adminGroup) {
        return new SignIn(accounts, adminGroup, InstantSource.system());
    }

    @Produces
    @Singleton
    ShowInstallation showInstallation(@ConfigProperty(name = "quarkus.application.version") String version,
            @ConfigProperty(name = "quarkus.oidc.auth-server-url") URI signInProvider) {
        return new ShowInstallation(new InstallationDetails(version, signInProvider.getHost()));
    }
}
