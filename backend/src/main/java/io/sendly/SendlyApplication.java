package io.sendly;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class SendlyApplication {
    public static void main(String[] args) {
        if (args.length == 1 && "--migrate-only".equals(args[0])) {
            String host = System.getenv().getOrDefault("DB_HOST", "localhost");
            org.flywaydb.core.Flyway.configure()
                    .dataSource(
                            "jdbc:postgresql://" + host + ":5432/sendly",
                            "sendly",
                            System.getenv("DB_PASSWORD"))
                    .load()
                    .migrate();
            return;
        }
        SpringApplication.run(SendlyApplication.class, args);
    }
}
