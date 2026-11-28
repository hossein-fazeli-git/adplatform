package com.example.ads.campaign;

import com.example.ads.common.PageResponse;
import com.example.ads.common.RequestValidationException;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/campaigns")
public class CampaignController {

    private static final int MAX_PAGE_SIZE = 100;

    private final CampaignService service;

    public CampaignController(CampaignService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<CampaignResponse> create(@Valid @RequestBody CampaignCreateRequest request) {
        Campaign created = service.create(request);
        return ResponseEntity.created(URI.create("/api/campaigns/" + created.getId()))
                .body(CampaignResponse.from(created));
    }

    @GetMapping("/{id}")
    public CampaignResponse get(@PathVariable Long id) {
        return CampaignResponse.from(service.get(id));
    }

    @GetMapping
    public PageResponse<CampaignResponse> list(
            @RequestParam(required = false) CampaignStatus status,
            @RequestParam(required = false) Long advertiserId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (page < 0) {
            throw new RequestValidationException("page", "must be 0 or greater");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new RequestValidationException("size", "must be between 1 and " + MAX_PAGE_SIZE);
        }
        return PageResponse.of(service.list(status, advertiserId, page, size).map(CampaignResponse::from));
    }

    @PutMapping("/{id}")
    public CampaignResponse update(@PathVariable Long id, @Valid @RequestBody CampaignUpdateRequest request) {
        return CampaignResponse.from(service.update(id, request));
    }

    @PatchMapping("/{id}/status")
    public CampaignResponse changeStatus(@PathVariable Long id, @Valid @RequestBody CampaignStatusRequest request) {
        return CampaignResponse.from(service.changeStatus(id, request.status()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
