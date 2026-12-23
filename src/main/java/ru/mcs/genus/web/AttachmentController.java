package ru.mcs.genus.web;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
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
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.config.GenusProperties;
import ru.mcs.genus.files.AttachmentService;
import ru.mcs.genus.files.AttachmentService.FileContent;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.security.GenusUserDetails;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;

@Controller
public class AttachmentController {

    /** Только эти типы открываются в браузере; всё остальное, включая SVG и HTML, скачивается. */
    private static final Set<String> INLINE_TYPES = Set.of("image/jpeg", "image/png", "image/gif", "image/webp",
            "application/pdf");

    private final AttachmentService attachments;
    private final GenusProperties props;

    public AttachmentController(AttachmentService attachments, GenusProperties props) {
        this.attachments = attachments;
        this.props = props;
    }

    private int org() {
        return props.defaultOrgId();
    }

    @GetMapping("/records/{guid}/files")
    public String page(@PathVariable UUID guid, Model model, @AuthenticationPrincipal GenusUserDetails me) {
        try {
            model.addAttribute("page", attachments.page(org(), me.userId(), guid));
        } catch (AccessException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("error", null);
        return "records/files";
    }

    @PostMapping("/records/{guid}/files")
    public String upload(@PathVariable UUID guid, @RequestParam("file") MultipartFile file,
                         @RequestParam(required = false) String kind, @RequestParam(required = false) String title,
                         @RequestParam(required = false) String description, Model model,
                         @AuthenticationPrincipal GenusUserDetails me) throws IOException {
        try {
            if (file.isEmpty()) {
                throw new PivotException("Choose a file to upload");
            }
            attachments.upload(org(), me.userId(), guid, kind, title, description, file.getOriginalFilename(),
                    file.getContentType(), file.getInputStream());
            return "redirect:/records/" + guid + "/files";
        } catch (PivotException e) {
            model.addAttribute("page", attachments.page(org(), me.userId(), guid));
            model.addAttribute("error", e.getMessage());
            return "records/files";
        }
    }

    @GetMapping("/files/{id}")
    public ResponseEntity<InputStreamResource> download(@PathVariable UUID id,
                                                        @RequestParam(defaultValue = "false") boolean thumb,
                                                        @AuthenticationPrincipal GenusUserDetails me) {
        FileContent f;
        try {
            f = attachments.open(org(), me.userId(), id, thumb);
        } catch (AccessException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        boolean inline = INLINE_TYPES.contains(f.contentType());
        ContentDisposition cd = (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(f.fileName(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.contentType()))
                .contentLength(f.length())
                .header(HttpHeaders.CONTENT_DISPOSITION, cd.toString())
                .cacheControl(CacheControl.noStore())
                .body(new InputStreamResource(f.stream()));
    }

    @PostMapping("/files/{id}/delete")
    public String delete(@PathVariable UUID id, @AuthenticationPrincipal GenusUserDetails me) {
        UUID record = attachments.delete(org(), me.userId(), id);
        return "redirect:/records/" + record + "/files";
    }

    @PostMapping("/files/{id}/primary")
    public String primary(@PathVariable UUID id, @AuthenticationPrincipal GenusUserDetails me) {
        UUID record = attachments.makePrimary(org(), me.userId(), id);
        return "redirect:/records/" + record + "/files";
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

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.PAYLOAD_TOO_LARGE)
    @ResponseBody
    public String tooLarge(MaxUploadSizeExceededException e) {
        return "The file is too large";
    }
}
