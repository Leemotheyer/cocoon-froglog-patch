package rip.moth.cocoonshell.froglog;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Read-only matcher between filtered Froglog entries and Cocoon library rows. */
public final class FroglogSmartFolderMatcher {
    private FroglogSmartFolderMatcher() {}

    public static final class Membership {
        private final Set<String> targets = new HashSet<String>();
        private final Set<String> titles = new HashSet<String>();
        private final Set<String> mappedKeys = new HashSet<String>();
        private final Set<String> matchingKeys = new HashSet<String>();
        private final Set<String> declinedKeys = new HashSet<String>();

        Membership(List<FroglogSmartFolderFilter.Entry> entries, Map<String, String> links) {
            for (int i = 0; i < entries.size(); i++) {
                FroglogSmartFolderFilter.Entry entry = entries.get(i);
                if (!entry.target.isEmpty()) {
                    targets.add(entry.target);
                }
                String title = comparable(entry.title);
                if (!title.isEmpty()) {
                    titles.add(title);
                }
            }
            if (links != null) {
                for (Map.Entry<String, String> link : links.entrySet()) {
                    String key = link.getKey();
                    String value = link.getValue();
                    if (key == null || value == null) {
                        continue;
                    }
                    if ("no".equals(value)) {
                        declinedKeys.add(key);
                    } else {
                        mappedKeys.add(key);
                        if (targets.contains(value)) {
                            matchingKeys.add(key);
                        }
                    }
                }
            }
        }

        public boolean matches(String title, String displayName, String platformId) {
            String platform = platformId == null ? "" : platformId;
            if (matchesKey(title, platform) || matchesKey(displayName, platform)) {
                return true;
            }
            // A mapping for this Cocoon row is authoritative: never fall back to a fuzzy title
            // match when the user mapped it to something else or declined it.
            if (hasMapping(title, platform) || hasMapping(displayName, platform)) {
                return false;
            }
            return titleMatches(title) || titleMatches(displayName);
        }

        private boolean hasMapping(String title, String platform) {
            if (title == null || title.trim().isEmpty()) {
                return false;
            }
            String key = FroglogMatch.linkKey(title, platform);
            return mappedKeys.contains(key) || declinedKeys.contains(key);
        }

        private boolean matchesKey(String title, String platform) {
            if (title == null || title.trim().isEmpty()) {
                return false;
            }
            String key = FroglogMatch.linkKey(title, platform);
            if (declinedKeys.contains(key)) {
                return false;
            }
            if (matchingKeys.contains(key)) {
                return true;
            }
            return false;
        }

        private boolean titleMatches(String title) {
            if (title == null || title.trim().isEmpty()) {
                return false;
            }
            return titles.contains(comparable(title));
        }
    }

    public static Membership membership(List<FroglogSmartFolderFilter.Entry> entries,
            Map<String, String> links) {
        return new Membership(entries == null ? new ArrayList<FroglogSmartFolderFilter.Entry>() : entries, links);
    }

    static String comparable(String title) {
        String normalized = FroglogMatch.normalizeTitle(title);
        return normalized.startsWith("the ") ? normalized.substring(4) : normalized;
    }
}
