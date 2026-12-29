package chunkyard.core;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Something a person or a program can ask Chunkyard to do. Use cases are the only way into the core,
 * and each of their public methods takes the {@link chunkyard.core.account.Actor} who is asking.
 */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.CLASS)
public @interface UseCase {
}
