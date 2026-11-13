package com.hyperlocal.notification.dto;

import com.hyperlocal.notification.enums.EventType;
import java.time.Instant;

public class RealtimeEvent<T> {
    private EventType type;
    private Instant timestamp;
    private T data;

    public RealtimeEvent() {
    }

    public RealtimeEvent(EventType type, Instant timestamp, T data) {
        this.type = type;
        this.timestamp = timestamp;
        this.data = data;
    }

    public EventType getType() {
        return type;
    }

    public void setType(EventType type) {
        this.type = type;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
    }

    public T getData() {
        return data;
    }

    public void setData(T data) {
        this.data = data;
    }
}
