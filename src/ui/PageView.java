package ui;


import java.time.LocalDate;
import java.util.Map;

/** Contract implemented by each FreshTrack screen. */
public interface PageView {
    String render(Map<String, String> query, LocalDate effectiveDate);
}
