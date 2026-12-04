package vn.quanlythuctap.server.socket;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface SocketRoute {
    /** Logical operation: READ, CREATE, UPDATE, DELETE */
    String operation();
    /** Resource path template, e.g. /rounds/{roundId}/status */
    String value() default "";
}
