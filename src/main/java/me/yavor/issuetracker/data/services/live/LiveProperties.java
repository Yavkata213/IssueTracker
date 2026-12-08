package me.yavor.issuetracker.data.services.live;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Settings under app.live: the limits of the live connection.
 *
 * @param authTimeout            how long a new connection may stay without sending a valid token
 * @param maxSubscriptions       topics one connection may follow
 * @param maxConnectionsPerUser  open connections (browser tabs) of one user
 * @param maxMessagesPerMinute   messages a connection may send; more closes it
 * @param maxDocMessagesPerMinute messages of the live text ({@code doc.*}) a connection may send: typing sends many
 * @param maxDocsPerConnection   issue texts one connection may have open
 */
@Validated
@ConfigurationProperties(prefix = "app.live")
public record LiveProperties(@NotNull @DurationMin(seconds = 1) Duration authTimeout,
                             @Min(1) int maxSubscriptions,
                             @Min(1) int maxConnectionsPerUser,
                             @Min(1) int maxMessagesPerMinute,
                             @Min(1) int maxDocMessagesPerMinute,
                             @Min(1) int maxDocsPerConnection) {
}
