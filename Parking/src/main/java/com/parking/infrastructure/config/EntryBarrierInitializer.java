package com.parking.infrastructure.config;

import com.parking.application.port.in.SynchronizeEntryBarrierUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * On startup, sets the entry barrier from the occupancy stored in the database
 * (the barrier itself keeps no state between restarts).
 */
@Component
@RequiredArgsConstructor
public class EntryBarrierInitializer implements ApplicationRunner {

    private final SynchronizeEntryBarrierUseCase synchronizeEntryBarrierUseCase;

    @Override
    public void run(ApplicationArguments args) {
        synchronizeEntryBarrierUseCase.synchronizeEntryBarrier();
    }
}
