package com.project_agh.remitlyproject;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@RestController
public class StockController {

    private final StringRedisTemplate redisTemplate;

    public StockController(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    // --- DTOs (Records) ---
    public record TradeRequest(String type) {}
    public record StockDto(String name, int quantity) {}
    public record BankStateDto(List<StockDto> stocks) {}
    public record WalletStateDto(String id, List<StockDto> stocks) {}
    public record LogEntry(String type, String wallet_id, String stock_name) {}
    public record LogResponse(List<LogEntry> log) {}

    // 1. POST /wallets/{wallet_id}/stocks/{stock_name}
    @PostMapping("/wallets/{wallet_id}/stocks/{stock_name}")
    public ResponseEntity<?> tradeStock(@PathVariable String wallet_id,
                                        @PathVariable String stock_name,
                                        @RequestBody TradeRequest request) {
        if (!"buy".equals(request.type()) && !"sell".equals(request.type())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid type"));
        }

        Object bankHasStock = redisTemplate.opsForHash().get("bank", stock_name);
        if (bankHasStock == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Stock does not exist"));
        }

        String logEntry = String.format("{\"type\":\"%s\",\"wallet_id\":\"%s\",\"stock_name\":\"%s\"}",
                request.type(), wallet_id, stock_name);

        String scriptStr;
        if ("buy".equals(request.type())) {
            scriptStr = """
                local bank_qty = tonumber(redis.call('HGET', 'bank', KEYS[1]) or '0')
                if bank_qty <= 0 then return -1 end
                redis.call('HINCRBY', 'bank', KEYS[1], -1)
                redis.call('HINCRBY', 'wallet:' .. KEYS[2], KEYS[1], 1)
                redis.call('RPUSH', 'log', ARGV[1])
                return 1
            """;
        } else {
            scriptStr = """
                local wallet_qty = tonumber(redis.call('HGET', 'wallet:' .. KEYS[2], KEYS[1]) or '0')
                if wallet_qty <= 0 then return -1 end
                redis.call('HINCRBY', 'wallet:' .. KEYS[2], KEYS[1], -1)
                redis.call('HINCRBY', 'bank', KEYS[1], 1)
                redis.call('RPUSH', 'log', ARGV[1])
                return 1
            """;
        }

        DefaultRedisScript<Long> script = new DefaultRedisScript<>(scriptStr, Long.class);
        Long result = redisTemplate.execute(script, List.of(stock_name, wallet_id), logEntry);

        if (result == null || result == -1L) {
            return ResponseEntity.badRequest().body(Map.of("error", "Insufficient stock"));
        }
        return ResponseEntity.ok().build();
    }

    // 2. GET /wallets/{wallet_id}
    @GetMapping("/wallets/{wallet_id}")
    public WalletStateDto getWallet(@PathVariable String wallet_id) {
        Map<Object, Object> rawData = redisTemplate.opsForHash().entries("wallet:" + wallet_id);
        List<StockDto> stocks = rawData.entrySet().stream()
                .map(e -> new StockDto(e.getKey().toString(), Integer.parseInt(e.getValue().toString())))
                .filter(s -> s.quantity() > 0)
                .collect(Collectors.toList());
        return new WalletStateDto(wallet_id, stocks);
    }

    // 3. GET /wallets/{wallet_id}/stocks/{stock_name}
    @GetMapping("/wallets/{wallet_id}/stocks/{stock_name}")
    public int getWalletStockQuantity(@PathVariable String wallet_id, @PathVariable String stock_name) {
        Object qty = redisTemplate.opsForHash().get("wallet:" + wallet_id, stock_name);
        return qty != null ? Integer.parseInt(qty.toString()) : 0;
    }

    // 4. GET /stocks
    @GetMapping("/stocks")
    public BankStateDto getBankStocks() {
        Map<Object, Object> rawData = redisTemplate.opsForHash().entries("bank");
        List<StockDto> stocks = rawData.entrySet().stream()
                .map(e -> new StockDto(e.getKey().toString(), Integer.parseInt(e.getValue().toString())))
                .collect(Collectors.toList());
        return new BankStateDto(stocks);
    }

    // 5. POST /stocks
    @PostMapping("/stocks")
    public ResponseEntity<?> setBankStocks(@RequestBody BankStateDto request) {
        redisTemplate.delete("bank");
        if (request.stocks() != null) {
            Map<String, String> dataMap = request.stocks().stream()
                    .collect(Collectors.toMap(StockDto::name, s -> String.valueOf(s.quantity())));
            if (!dataMap.isEmpty()) {
                redisTemplate.opsForHash().putAll("bank", dataMap);
            }
        }
        return ResponseEntity.ok().build();
    }

    // 6. GET /log
    @GetMapping("/log")
    public LogResponse getLog() {
        List<String> rawLogs = redisTemplate.opsForList().range("log", 0, -1);
        List<LogEntry> entries = new ArrayList<>();
        if (rawLogs != null) {
            for (String logStr : rawLogs) {
                logStr = logStr.replaceAll("[{}\"]", "");
                String[] parts = logStr.split(",");
                String type = parts[0].split(":")[1];
                String wallet_id = parts[1].split(":")[1];
                String stock_name = parts[2].split(":")[1];
                entries.add(new LogEntry(type, wallet_id, stock_name));
            }
        }
        return new LogResponse(entries);
    }

    // 7. POST /chaos
    @PostMapping("/chaos")
    public void chaos() {
        new Thread(() -> {
            try {
                Thread.sleep(100);
                System.exit(1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }).start();
    }
}
