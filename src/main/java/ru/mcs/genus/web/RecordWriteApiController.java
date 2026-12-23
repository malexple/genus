package ru.mcs.genus.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.mcs.genus.access.RecordWriteService;
import ru.mcs.genus.config.GenusProperties;
import ru.mcs.genus.pivot.model.MtRecord;
import ru.mcs.genus.security.GenusUserDetails;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/records")
public class RecordWriteApiController {

    public record WriteRequest(String name, Integer recordTypeId, Map<String, String> values) {
    }

    private final RecordWriteService writer;
    private final GenusProperties props;

    public RecordWriteApiController(RecordWriteService writer, GenusProperties props) {
        this.writer = writer;
        this.props = props;
    }

    @PostMapping("/{object}")
    public ResponseEntity<Map<String, UUID>> create(@PathVariable String object, @RequestBody WriteRequest req,
                                                    @AuthenticationPrincipal GenusUserDetails me) {
        MtRecord r = writer.create(props.defaultOrgId(), me.userId(), object, req.recordTypeId(), req.name(),
                req.values() == null ? Map.of() : req.values());
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("guid", r.getGuid()));
    }

    @PutMapping("/{guid}")
    public Map<String, UUID> update(@PathVariable UUID guid, @RequestBody WriteRequest req,
                                    @AuthenticationPrincipal GenusUserDetails me) {
        MtRecord r = writer.update(props.defaultOrgId(), me.userId(), guid, req.name(),
                req.values() == null ? Map.of() : req.values());
        return Map.of("guid", r.getGuid());
    }

    @DeleteMapping("/{guid}")
    public ResponseEntity<Void> delete(@PathVariable UUID guid, @AuthenticationPrincipal GenusUserDetails me) {
        writer.delete(props.defaultOrgId(), me.userId(), guid);
        return ResponseEntity.noContent().build();
    }
}
