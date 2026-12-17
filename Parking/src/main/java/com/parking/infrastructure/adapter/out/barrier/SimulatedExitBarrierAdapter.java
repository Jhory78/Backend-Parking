package com.parking.infrastructure.adapter.out.barrier;

import com.parking.application.port.out.ExitBarrierPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Software exit barrier used while there is no physical hardware: it only logs each opening. A hardware adapter
 * would implement {@link ExitBarrierPort} and replace this one with a Spring profile.
 */
@Slf4j
@Component
public class SimulatedExitBarrierAdapter implements ExitBarrierPort {

    @Override
    public void open(String plate) {
        log.info("Exit barrier opened for {}", plate);
    }
}
