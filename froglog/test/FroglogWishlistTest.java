import rip.moth.cocoonshell.froglog.FroglogWishlist;
import java.util.List;

public final class FroglogWishlistTest {
    public static void main(String[] args) {
        List<FroglogWishlist.Item> items = FroglogWishlist.parse(
                "[{\"id\":7,\"title\":\"Drakengard 3\",\"cover_image\":\"https://c\",\"dev\":\"Access Games\",\"rel_date\":\"2013-12-19\"}]");
        expect(1, items.size());
        expect(Long.valueOf(7), Long.valueOf(items.get(0).id));
        expect("Drakengard 3", items.get(0).title);
        expect("2013 · Access Games", items.get(0).meta);
        List<FroglogWishlist.Item> wrapped = FroglogWishlist.parse(
                "{\"is_public\":true,\"items\":[{\"id\":9,\"title\":\"Hades II\",\"img\":\"https://h\"}]}");
        expect(1, wrapped.size());
        expect("https://h", wrapped.get(0).coverUrl);
        System.out.println("FroglogWishlistTest ok");
    }

    private static void expect(Object want, Object got) {
        if (want == null ? got != null : !want.equals(got)) {
            throw new AssertionError("expected " + want + " but got " + got);
        }
    }
}
