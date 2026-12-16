package ru.practicum.stats.client;

import com.google.protobuf.Timestamp;
import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.client.inject.GrpcClient;
import ru.practicum.stats.collector.ActionTypeProto;
import ru.practicum.stats.collector.UserActionControllerGrpc;
import ru.practicum.stats.collector.UserActionProto;

import java.time.Instant;

@Slf4j
public class CollectorClient {

    @GrpcClient("collector")
    private UserActionControllerGrpc.UserActionControllerBlockingStub collectorStub;

    public void sendUserAction(long userId, long eventId, ActionTypeProto actionType) {
        sendUserAction(userId, eventId, actionType, Instant.now());
    }

    public void sendUserAction(long userId, long eventId, ActionTypeProto actionType, Instant timestamp) {
        Instant ts = timestamp != null ? timestamp : Instant.now();

        UserActionProto request = UserActionProto.newBuilder()
                .setUserId(userId)
                .setEventId(eventId)
                .setActionType(actionType)
                .setTimestamp(Timestamp.newBuilder()
                        .setSeconds(ts.getEpochSecond())
                        .setNanos(ts.getNano())
                        .build())
                .build();

        try {
            collectorStub.collectUserAction(request);
            log.debug("Отправлено действие в Collector: userId={}, eventId={}, action={}",
                    userId, eventId, actionType);
        } catch (Exception e) {
            log.error("Ошибка отправки действия в Collector: userId={}, eventId={}, action={}",
                    userId, eventId, actionType, e);
        }
    }
}