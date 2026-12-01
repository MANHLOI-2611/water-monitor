package com.watermonitor.watermonitor;

import org.springframework.web.bind.annotation.*;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@RestController
@RequestMapping("/api")
public class HistoryController {

    // Quá 30 giây không nhận được gói nào từ ESP32 => coi là mất kết nối
    // (ESP32 gửi heartbeat mỗi 10 giây)
    private static final long CONNECTION_TIMEOUT_MS = 30_000;

    private final List<HistoryEvent> history = new ArrayList<>();
    private String lastStatus = "";

    // Dữ liệu mới nhất từ ESP32
    private long lastSeenMillis = 0;
    private String currentStatus = "SAFE";
    private double currentWaterLevel = 0;
    private boolean waterSensorOk = true;
    private boolean tiltSensorOk = true;

    private final DateTimeFormatter formatter =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    // ESP32 gửi: {"status":"SAFE","waterLevel":12.3,"waterSensorOk":true,"tiltSensorOk":true}
    public record StatusRequest(
            String status,
            Double waterLevel,
            Boolean waterSensorOk,
            Boolean tiltSensorOk
    ) {}

    // Trang web nhận từ GET /api/status
    public record StatusResponse(
            boolean connected,
            String status,
            double waterLevel,
            boolean waterSensorOk,
            boolean tiltSensorOk
    ) {}

    public record HistoryEvent(
            String time,
            String status,
            String message
    ) {}

    @PostMapping("/status")
    public synchronized String receiveStatus(
            @RequestBody StatusRequest request) {

        if (request == null || request.status() == null) {
            return "Invalid status";
        }

        String status = request.status().toUpperCase();

        if (!status.equals("SAFE")
                && !status.equals("FLOOD")
                && !status.equals("LANDSLIDE")
                && !status.equals("BOTH")) {
            return "Unknown status";
        }

        // Cập nhật dữ liệu mới nhất + thời điểm nhận (heartbeat)
        lastSeenMillis = System.currentTimeMillis();
        currentStatus = status;
        currentWaterLevel = request.waterLevel() != null ? request.waterLevel() : 0;
        waterSensorOk = request.waterSensorOk() == null || request.waterSensorOk();
        tiltSensorOk = request.tiltSensorOk() == null || request.tiltSensorOk();

        // Chỉ ghi lịch sử khi trạng thái thay đổi
        if (!status.equals(lastStatus)) {

            String message = switch (status) {
                case "SAFE" -> "An toàn";
                case "FLOOD" -> "Ngập";
                case "LANDSLIDE" -> "Sạt lở";
                case "BOTH" -> "Ngập và sạt lở";
                default -> status;
            };

            String time = LocalDateTime.now(
                    ZoneId.of("Asia/Ho_Chi_Minh")
            ).format(formatter);

            history.add(new HistoryEvent(time, status, message));

            if (history.size() > 500) {
                history.remove(0);
            }

            lastStatus = status;
        }

        return "OK";
    }

    // Trang web gọi mỗi 2 giây
    @GetMapping("/status")
    public synchronized StatusResponse getStatus() {
        boolean connected = lastSeenMillis > 0
                && System.currentTimeMillis() - lastSeenMillis < CONNECTION_TIMEOUT_MS;

        return new StatusResponse(
                connected,
                currentStatus,
                currentWaterLevel,
                waterSensorOk,
                tiltSensorOk
        );
    }

    @GetMapping("/history")
    public synchronized List<HistoryEvent> getHistory() {
        List<HistoryEvent> result = new ArrayList<>(history);
        Collections.reverse(result);
        return result;
    }
}