package chunkyard.core.account;

import java.util.Set;

import chunkyard.core.server.ServerId;

/**
 * Somebody who has signed in, and what they can do in Chunkyard.
 *
 * @param servers the ones they help on. An admin can do everything on all of them anyway
 */
public record Helper(Account account, Set<ServerId> servers) {
}
