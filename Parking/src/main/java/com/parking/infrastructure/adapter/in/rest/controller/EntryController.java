package com.parking.infrastructure.adapter.in.rest.controller;

import com.parking.application.port.in.CancelEntryCommand;
import com.parking.application.port.in.CancelEntryUseCase;
import com.parking.application.port.in.FindEntriesUseCase;
import com.parking.application.port.in.RecognizePlateUseCase;
import com.parking.application.port.in.RegisterEntryUseCase;
import com.parking.application.port.in.RegisterExitUseCase;
import com.parking.domain.entity.EntryHistoryQuery;
import com.parking.domain.entity.EntryStatus;
import com.parking.domain.entity.VehicleStatus;
import com.parking.domain.entity.VehicleType;
import com.parking.infrastructure.adapter.in.rest.dto.EntryHistoryResponse;
import com.parking.infrastructure.adapter.in.rest.dto.EntryResponse;
import com.parking.infrastructure.adapter.in.rest.dto.PlateRecognitionResponse;
import com.parking.infrastructure.adapter.in.rest.dto.ReasonRequest;
import com.parking.infrastructure.adapter.in.rest.dto.RegisterEntryRequest;
import com.parking.infrastructure.adapter.in.rest.dto.RegisterExitRequest;
import com.parking.infrastructure.adapter.in.rest.dto.VehicleStatusResponse;
import com.parking.infrastructure.adapter.in.rest.mapper.EntryRestMapper;
import com.parking.infrastructure.utils.constants.ApiRoutes;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

/**
 * Vehicle entries and exits by plate (Sprint 3). Available to operators and administrators.
 */
@RestController
@RequestMapping(ApiRoutes.ENTRIES)
@RequiredArgsConstructor
public class EntryController {

    private final RecognizePlateUseCase recognizePlateUseCase;
    private final RegisterEntryUseCase registerEntryUseCase;
    private final RegisterExitUseCase registerExitUseCase;
    private final CancelEntryUseCase cancelEntryUseCase;
    private final FindEntriesUseCase findEntriesUseCase;
    private final EntryRestMapper mapper;

    /** RF-01, RF-02, RF-04, RF-11: reads the plate of a photo. Registers nothing. */
    @PostMapping(path = ApiRoutes.ENTRIES_RECOGNIZE, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PlateRecognitionResponse recognize(@RequestPart("image") MultipartFile image) throws IOException {
        return mapper.toResponse(recognizePlateUseCase.recognize(image.getBytes()));
    }

    /** RF-03..11: registers the entry confirmed by the operator and assigns a space. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EntryResponse registerEntry(@Valid @RequestBody RegisterEntryRequest request,
                                       @AuthenticationPrincipal(expression = "id") Long currentUserId) {
        return mapper.toResponse(registerEntryUseCase.registerEntry(mapper.toCommand(request, currentUserId)));
    }

    /**
     * RF-56: the operator types the plate of a vehicle that already paid. Closes its entry, frees its space and
     * opens the exit barrier; 409 when it has to pay first or pay extra time.
     */
    @PostMapping(ApiRoutes.ENTRIES_EXIT)
    public EntryResponse registerExit(@Valid @RequestBody RegisterExitRequest request,
                                      @AuthenticationPrincipal(expression = "id") Long currentUserId) {
        VehicleStatus status = registerExitUseCase.registerExit(request.plate(), currentUserId);
        return mapper.toResponse(status.entry(), status.validPayments());
    }

    /**
     * RF-23, RF-24, RF-56: the camera of the exit reads the plate (JPEG or PNG up to 5 MB) and the barrier opens
     * if the vehicle paid; 409 when it has to pay first, 422 when the plate cannot be read.
     */
    @PostMapping(path = ApiRoutes.ENTRIES_EXIT_CAMERA, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public EntryResponse registerExitByCamera(@RequestPart("image") MultipartFile image,
                                              @AuthenticationPrincipal(expression = "id") Long currentUserId)
            throws IOException {
        VehicleStatus status = registerExitUseCase.registerExitByCamera(image.getBytes(), currentUserId);
        return mapper.toResponse(status.entry(), status.validPayments());
    }

    /**
     * Cancels an entry registered by mistake (e.g. a misread plate): no charge, and the space is freed at once.
     * Operators can do it in the first {@link CancelEntryUseCase#OPERATOR_CANCELLATION_WINDOW}; administrators always.
     */
    @PostMapping(ApiRoutes.ENTRY_CANCEL)
    public EntryResponse cancelEntry(@PathVariable Long entryId, @Valid @RequestBody ReasonRequest request,
                                     @AuthenticationPrincipal(expression = "id") Long currentUserId) {
        return mapper.toResponse(cancelEntryUseCase.cancelEntry(
                new CancelEntryCommand(entryId, request.reason(), currentUserId)));
    }

    /** RF-10: vehicles inside, most recent entry first. */
    @GetMapping(ApiRoutes.ENTRIES_ACTIVE)
    public List<EntryResponse> findActiveEntries() {
        return mapper.toResponses(findEntriesUseCase.findActiveEntries());
    }

    /** RF-47: where the vehicle is now (its space) and since when. 404 when the plate has no entries. */
    @GetMapping(ApiRoutes.ENTRIES_VEHICLE_STATUS)
    public VehicleStatusResponse findVehicleStatus(@PathVariable String plate) {
        return mapper.toResponse(findEntriesUseCase.findVehicleStatus(plate));
    }

    /** RF-10, RF-46: entry history, closed entries included, most recent first. Every filter is optional. */
    @GetMapping
    public EntryHistoryResponse findHistory(@RequestParam(required = false) String plate,
                                            @RequestParam(required = false) VehicleType vehicleType,
                                            @RequestParam(required = false) EntryStatus status,
                                            @RequestParam(required = false) Instant from,
                                            @RequestParam(required = false) Instant to,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return mapper.toResponse(findEntriesUseCase.findHistory(new EntryHistoryQuery(plate, vehicleType, status, from, to, page, size)));
    }
}
