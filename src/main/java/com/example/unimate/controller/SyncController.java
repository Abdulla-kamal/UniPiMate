package com.example.unimate.controller;

import com.example.unimate.synchronization.SyncWorker;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/sync")
@SecurityRequirement(name = "bearer")
public class SyncController {
    private final SyncWorker worker;

    public SyncController(SyncWorker worker) {
        this.worker = worker;
    }

    @GetMapping
    public SyncWorker.Status status() {
        return worker.status();
    }

    @PostMapping("/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Queue failed events for immediate retry")
    public long retry() {
        return worker.requeue(false);
    }

    @PostMapping("/reconcile")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Replay retained events using the current MongoDB documents")
    public long reconcile() {
        return worker.requeue(true);
    }
}
