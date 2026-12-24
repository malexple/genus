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
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.access.VisibilityService;
import ru.mcs.genus.archive.ExportSelection;
import ru.mcs.genus.book.BookDataService;
import ru.mcs.genus.book.BookModel.BookData;
import ru.mcs.genus.book.BookModel.BookOptions;
import ru.mcs.genus.book.BookModel.Detail;
import ru.mcs.genus.book.BookModel.Embed;
import ru.mcs.genus.book.PdfBookRenderer;
import ru.mcs.genus.config.GenusProperties;
import ru.mcs.genus.pivot.model.MtRecord;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.pivot.repo.RecordRepository;
import ru.mcs.genus.security.GenusUserDetails;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** PDF-книга родословной. */
@Controller
public class BookController {

    private final BookDataService books;
    private final PdfBookRenderer renderer;
    private final VisibilityService visibility;
    private final RecordRepository records;
    private final GenusProperties props;

    public BookController(BookDataService books, PdfBookRenderer renderer, VisibilityService visibility,
                          RecordRepository records, GenusProperties props) {
        this.books = books;
        this.renderer = renderer;
        this.visibility = visibility;
        this.records = records;
        this.props = props;
    }

    private int org() {
        return props.defaultOrgId();
    }

    @GetMapping("/book/{guid}")
    public String form(@PathVariable UUID guid, Model model, @AuthenticationPrincipal GenusUserDetails me) {
        if (!visibility.canSeeFully(org(), me.userId(), guid)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("guid", guid);
        model.addAttribute("name", records.find(org(), guid).map(MtRecord::getName).orElse(""));
        return "book/form";
    }

    @PostMapping("/book/{guid}")
    public ResponseEntity<StreamingResponseBody> build(@PathVariable UUID guid,
                                                       @RequestParam(defaultValue = "3") int ancestors,
                                                       @RequestParam(defaultValue = "BOTH") ExportSelection.Line line,
                                                       @RequestParam(defaultValue = "1") int descendants,
                                                       @RequestParam(defaultValue = "false") boolean siblings,
                                                       @RequestParam(defaultValue = "FULL") Detail detail,
                                                       @RequestParam(defaultValue = "false") boolean includeLimited,
                                                       @RequestParam(defaultValue = "true") boolean photos,
                                                       @RequestParam(defaultValue = "DATA") Embed embed,
                                                       @RequestParam(required = false) String title,
                                                       @AuthenticationPrincipal GenusUserDetails me) {
        BookData data = books.prepare(org(), me.userId(), new BookOptions(
                new ExportSelection(guid, ancestors, descendants, siblings, line, false), title, detail,
                includeLimited, photos, embed));
        StreamingResponseBody body = out -> renderer.render(data, out);
        String fileName = "genus-book-" + java.time.LocalDate.now() + ".pdf";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(fileName, StandardCharsets.UTF_8).build().toString())
                .body(body);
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
