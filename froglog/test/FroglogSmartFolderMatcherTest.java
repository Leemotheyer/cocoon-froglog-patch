import rip.moth.cocoonshell.froglog.FroglogSmartFolderFilter;
import rip.moth.cocoonshell.froglog.FroglogSmartFolderFilter.Entry;
import rip.moth.cocoonshell.froglog.FroglogSmartFolderMatcher;
import rip.moth.cocoonshell.froglog.FroglogSmartFolderMatcher.Membership;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class FroglogSmartFolderMatcherTest {
    public static void main(String[] args) {
        String onlyFirst = "[{\"id\":1,\"title\":\"Drakengard\",\"status\":\"Completed\"}]";
        List<Entry> first = FroglogSmartFolderFilter.filter(
                FroglogSmartFolderFilter.COMPLETED, onlyFirst, "[]", "[]", "");
        Membership firstMembership = FroglogSmartFolderMatcher.membership(first, new HashMap<String, String>());
        expect(true, Boolean.valueOf(firstMembership.matches("Drakengard", "", "PlayStation 2")));
        // A sequel must not match the first game through a prefix.
        expect(false, Boolean.valueOf(firstMembership.matches("Drakengard 3", "", "PlayStation 3")));
        expect(false, Boolean.valueOf(firstMembership.matches("Drakengard 2", "", "PlayStation 2")));

        String all = "["
                + "{\"id\":1,\"title\":\"Drakengard\",\"status\":\"Completed\"},"
                + "{\"id\":2,\"title\":\"Drakengard 3\",\"status\":\"Completed\"},"
                + "{\"id\":3,\"title\":\"Hades\",\"status\":\"Completed\"}"
                + "]";
        List<Entry> entries = FroglogSmartFolderFilter.filter(
                FroglogSmartFolderFilter.COMPLETED, all, "[]", "[]", "");

        Map<String, String> links = new HashMap<String, String>();
        links.put("drakengard 3|playstation 3", "game:2");
        Membership membership = FroglogSmartFolderMatcher.membership(entries, links);
        expect(true, Boolean.valueOf(membership.matches("Drakengard 3", "", "PlayStation 3")));

        Map<String, String> wrong = new HashMap<String, String>();
        wrong.put("drakengard 3|playstation 3", "game:99");
        Membership mappedWrong = FroglogSmartFolderMatcher.membership(entries, wrong);
        // A stored mapping to a game outside this folder is authoritative.
        expect(false, Boolean.valueOf(mappedWrong.matches("Drakengard 3", "", "PlayStation 3")));

        Map<String, String> declined = new HashMap<String, String>();
        declined.put("hades|pc", "no");
        Membership declinedMembership = FroglogSmartFolderMatcher.membership(entries, declined);
        expect(false, Boolean.valueOf(declinedMembership.matches("Hades", "", "PC")));

        Membership exact = FroglogSmartFolderMatcher.membership(entries, new HashMap<String, String>());
        expect(true, Boolean.valueOf(exact.matches("Hades", "", "PC")));
        expect(false, Boolean.valueOf(exact.matches("Hades II", "", "PC")));
        expect(true, Boolean.valueOf(exact.matches("Drakengard", "", "PlayStation 2")));
        expect(false, Boolean.valueOf(exact.matches("Drakengard 2", "", "PlayStation 2")));
        System.out.println("FroglogSmartFolderMatcherTest ok");
    }

    private static void expect(Object want, Object got) {
        if (want == null ? got != null : !want.equals(got)) {
            throw new AssertionError("expected " + want + " but got " + got);
        }
    }
}
