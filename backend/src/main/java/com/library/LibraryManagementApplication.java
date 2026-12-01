package com.library;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Application entry point.
 *
 * <p>{@code @SpringBootApplication} bundles three annotations:
 * {@code @Configuration} (this class may define beans),
 * {@code @EnableAutoConfiguration} (configure Tomcat, Hibernate and Jackson from
 * what is on the classpath) and {@code @ComponentScan} (discover annotated
 * classes from this package downwards).
 *
 * <p>That last one is why this class sits directly in {@code com.library} rather
 * than in a sub-package: scanning starts here, so every controller, service and
 * repository below it is found automatically.
 */
@SpringBootApplication
// Registers the @ConfigurationProperties records (JwtProperties,
// LibraryProperties) so configuration is bound and validated at startup.
@ConfigurationPropertiesScan
/*
 * Enables the reservation expiry sweep (ReservationService).
 *
 * Spring's own scheduler - no Quartz, no external job runner. The sweep is
 * housekeeping rather than a correctness mechanism: reservation rules and
 * analytics already evaluate expiry against the calendar, so the API is
 * correct whether or not it has run. Set
 * library.reservation.expiry-sweep-cron to "-" to turn it off.
 */
@EnableScheduling
public class LibraryManagementApplication {

    public static void main(String[] args) {
        SpringApplication.run(LibraryManagementApplication.class, args);
    }
}
