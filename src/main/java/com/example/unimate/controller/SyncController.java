package com.example.unimate.controller;

import com.example.unimate.synchronization.SyncWorker;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

// Let administrators monitor graph delivery and queue work for the background worker.
@RestController
@RequestMapping("/api/admin/sync")
@SecurityRequirement(name = "bearer")
public class SyncController {
    private final SyncWorker worker;

    // Use the running worker so admin requests share its event queue.
    public SyncController(SyncWorker worker) {
        this.worker = worker;
    }

    // Show the count in each state and the most recent failure type.
    @GetMapping
    public SyncWorker.Status status() {
        return worker.status();
    }

    // Reset failed events only. The response counts events queued for another attempt.
    @PostMapping("/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Queue failed events for immediate retry")
    public long retry() {
        return worker.requeue(false);
    }

    // Replay failed and completed events. Each replay reads the latest MongoDB state.
    @PostMapping("/reconcile")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Replay retained events using the current MongoDB documents")
    public long reconcile() {
        return worker.requeue(true);
    }
}
