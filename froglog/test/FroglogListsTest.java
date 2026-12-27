import rip.moth.cocoonshell.froglog.FroglogLists;
import java.util.List;

public final class FroglogListsTest {
    public static void main(String[] args) {
        List<FroglogLists.Summary> lists = FroglogLists.parseSummaries(
                "[{\"id\":3,\"name\":\"Favourites\",\"description\":\"d\",\"is_public\":true,"
                        + "\"member_count\":5,\"played_count\":2,\"owner_username\":\"alex\","
                        + "\"thumbnails\":[\"https://one\"]}]");
        expect(1, lists.size());
        expect("Favourites", lists.get(0).name);
        expect("https://one", lists.get(0).coverUrl);
        expect("5 games · 2 played · by alex", lists.get(0).meta("me"));
        FroglogLists.Detail detail = FroglogLists.parseDetail(
                "{\"id\":3,\"name\":\"Favourites\",\"owner_username\":\"alex\",\"members\":["
                        + "{\"id\":1,\"title\":\"Drakengard 3\",\"game_id\":44},"
                        + "{\"id\":2,\"title\":\"Live\",\"live_service_game_id\":9},"
                        + "{\"id\":3,\"title\":\"Other\"}]}");
        expect(3, detail.members.size());
        expect(Long.valueOf(44), Long.valueOf(detail.members.get(0).gameId));
        expect(Long.valueOf(9), Long.valueOf(detail.members.get(1).liveId));
        System.out.println("FroglogListsTest ok");
    }

    private static void expect(Object want, Object got) {
        if (want == null ? got != null : !want.equals(got)) {
            throw new AssertionError("expected " + want + " but got " + got);
        }
    }
}
