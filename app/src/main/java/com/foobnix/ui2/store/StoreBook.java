package com.foobnix.ui2.store;

import com.foobnix.android.utils.TxtUtils;
import com.foobnix.opds.Link;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class StoreBook {
    public final int gutenbergId;
    public final String title;
    public final String author;
    public String coverUrl;
    public String epubUrl;
    public String description;
    public final List<String> subjects;
    public final Link downloadLink;
    public final String sourceTag;

    public StoreBook(int gutenbergId,
                     String title,
                     String author,
                     String coverUrl,
                     String epubUrl,
                     String description,
                     List<String> subjects,
                     Link downloadLink,
                     String sourceTag) {
        this.gutenbergId = gutenbergId;
        this.title = TxtUtils.nullToEmpty(title).trim();
        this.author = TxtUtils.nullToEmpty(author).trim();
        this.coverUrl = coverUrl;
        this.epubUrl = epubUrl;
        this.description = TxtUtils.nullToEmpty(description).trim();
        this.subjects = subjects != null ? new ArrayList<>(subjects) : new ArrayList<>();
        this.downloadLink = downloadLink;
        this.sourceTag = sourceTag;
    }

    public String getEffectiveCoverUrl() {
        if (TxtUtils.isNotEmpty(coverUrl)) {
            return coverUrl;
        }
        if (gutenbergId > 0) {
            return "https://www.gutenberg.org/cache/epub/" + gutenbergId + "/pg" + gutenbergId + ".cover.medium.jpg";
        }
        return null;
    }

    public String getEffectiveEpubUrl() {
        if (TxtUtils.isNotEmpty(epubUrl)) {
            return epubUrl;
        }
        if (downloadLink != null && TxtUtils.isNotEmpty(downloadLink.href)) {
            return downloadLink.href;
        }
        if (gutenbergId > 0) {
            return "https://www.gutenberg.org/ebooks/" + gutenbergId + ".epub3.images";
        }
        return null;
    }

    public boolean isDefaultGutenbergEpub() {
        return gutenbergId > 0 && TxtUtils.isEmpty(epubUrl) && (downloadLink == null || TxtUtils.isEmpty(downloadLink.href));
    }

    public List<String> getSubjects() {
        return Collections.unmodifiableList(subjects);
    }
}
