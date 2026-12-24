package ru.mcs.genus.web;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.access.VisibilityService;
import ru.mcs.genus.archive.ArchiveExportService;
import ru.mcs.genus.archive.ArchiveExportService.ExportPlan;
import ru.mcs.genus.archive.ArchiveFormatException;
import ru.mcs.genus.archive.ArchiveImportService;
import ru.mcs.genus.archive.ArchiveImportService.Mode;
import ru.mcs.genus.archive.ArchiveImportService.Summary;
import ru.mcs.genus.archive.ArchiveScheduling;
import ru.mcs.genus.archive.ExportSelection;
import ru.mcs.genus.archive.ImportException;
import ru.mcs.genus.book.PdfArchiveExtractor;
import ru.mcs.genus.config.GenusProperties;
import ru.mcs.genus.pivot.model.MtRecord;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.pivot.repo.RecordRepository;
import ru.mcs.genus.schema.AdminRepository;
import ru.mcs.genus.security.GenusUserDetails;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Выгрузка и загрузка архивов .genus. */
@Controller
public class ArchiveController {

    private final ArchiveExportService export;
    private final ArchiveImportService importer;
    private final VisibilityService visibility;
    private final RecordRepository records;
    private final AdminRepository admins;
    private final GenusProperties props;

    public ArchiveController(ArchiveExportService export, ArchiveImportService importer, VisibilityService visibility,
                             RecordRepository records, AdminRepository admins, GenusProperties props) {
        this.export = export;
        this.importer = importer;
        this.visibility = visibility;
        this.records = records;
        this.admins = admins;
        this.props = props;
    }

    private int org() {
        return props.defaultOrgId();
    }

    @GetMapping("/export/{guid}")
    public String exportForm(@PathVariable UUID guid, Model model, @AuthenticationPrincipal GenusUserDetails me) {
        if (!visibility.canSeeFully(org(), me.userId(), guid)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("guid", guid);
        model.addAttribute("name", records.find(org(), guid).map(MtRecord::getName).orElse(""));
        return "archive/export";
    }

    @PostMapping("/export/{guid}")
    public ResponseEntity<StreamingResponseBody> exportDownload(@PathVariable UUID guid,
                                                                @RequestParam(defaultValue = "3") int ancestors,
                                                                @RequestParam(defaultValue = "1") int descendants,
                                                                @RequestParam(defaultValue = "false") boolean siblings,
                                                                @RequestParam(defaultValue = "BOTH") ExportSelection.Line line,
                                                                @RequestParam(defaultValue = "true") boolean files,
                                                                @AuthenticationPrincipal GenusUserDetails me) {
        ExportPlan plan = export.prepare(org(), me.userId(),
                new ExportSelection(guid, ancestors, descendants, siblings, line, files));
        StreamingResponseBody body = out -> export.write(plan, out);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(plan.fileName(), StandardCharsets.UTF_8).build().toString())
                .body(body);
    }

    @GetMapping("/import")
    public String importForm(Model model) {
        model.addAttribute("error", null);
        return "archive/import";
    }

    @PostMapping("/import/preview")
    public String preview(@RequestParam("file") MultipartFile file, Model model,
                          @AuthenticationPrincipal GenusUserDetails me) throws IOException {
        if (file.isEmpty()) {
            model.addAttribute("error", "Choose a .genus file");
            return "archive/import";
        }
        Path dir = ArchiveScheduling.importDir(props);
        Files.createDirectories(dir);
        UUID id = UUID.randomUUID();
        Path target = tempFile(me.userId(), id);
        file.transferTo(target);
        try {
            PdfArchiveExtractor.unwrapIfPdf(target);
        } catch (ArchiveFormatException e) {
            Files.deleteIfExists(target);
            model.addAttribute("error", e.getMessage());
            return "archive/import";
        }
        try {
            Summary summary = importer.preview(org(), me.userId(), target, Mode.COPY);
            fillPreview(model, id, summary, me);
            return "archive/import-preview";
        } catch (ArchiveFormatException | AccessException e) {
            Files.deleteIfExists(target);
            model.addAttribute("error", e.getMessage());
            return "archive/import";
        }
    }

    @PostMapping("/import/{id}/run")
    public String run(@PathVariable UUID id, @RequestParam(defaultValue = "COPY") Mode mode, Model model,
                      @AuthenticationPrincipal GenusUserDetails me) throws IOException {
        Path target = tempFile(me.userId(), id);
        if (!Files.exists(target)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        try {
            Summary summary = importer.run(org(), me.userId(), target, mode);
            Files.deleteIfExists(target);
            model.addAttribute("summary", summary);
            return "archive/import-result";
        } catch (ImportException e) {
            fillPreview(model, id, new Summary(Map.of(), 0, List.of(), e.errors(), null), me);
            return "archive/import-preview";
        } catch (ArchiveFormatException | PivotException e) {
            fillPreview(model, id, new Summary(Map.of(), 0, List.of(), List.of(e.getMessage()), null), me);
            return "archive/import-preview";
        }
    }

    @PostMapping("/import/{id}/cancel")
    public String cancel(@PathVariable UUID id, @AuthenticationPrincipal GenusUserDetails me) throws IOException {
        Files.deleteIfExists(tempFile(me.userId(), id));
        return "redirect:/import";
    }

    private void fillPreview(Model model, UUID id, Summary summary, GenusUserDetails me) {
        model.addAttribute("id", id);
        model.addAttribute("summary", summary);
        model.addAttribute("admin", admins.isAdmin(me.userId()));
    }

    private Path tempFile(UUID userId, UUID id) {
        return ArchiveScheduling.importDir(props).resolve(userId + "_" + id + ".genus");
    }

    @ExceptionHandler(AccessException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    @ResponseBody
    public String denied(AccessException e) {
        return e.getMessage();
    }

    @ExceptionHandler(PivotException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ResponseBody
    public String bad(PivotException e) {
        return e.getMessage();
    }
}
