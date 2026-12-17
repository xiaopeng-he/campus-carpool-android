package com.hexp.campuscarpool.domain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class Catalog {
    public static final String ORIGIN = "丰台校区";
    public static final String CAMPUS_ID = "fengtai";

    private static final Place CAMPUS = new Place(CAMPUS_ID, ORIGIN, "校区", "丰台", "中央民族大学丰台校区", "");

    private static final Place LIULIQIAO = new Place("liuliqiao", "六里桥地铁站",
            "交通枢纽", "丰台 · 六里桥", "", "");

    public record Place(String id, String name, String category, String area, String address,
                        String description) {}

    public record Segment(String mode, String description, int minutes, int cents, RideRouteLink carpoolLink) {
        public boolean shared() {
            return carpoolLink != null;
        }

        public int perPerson(int partySize) {
            return Fare.perPerson(cents, shared(), partySize);
        }
    }

    public record Route(String id, String placeId, String name, List<Segment> segments) {
        public RideRouteLink carpoolLink() {
            for (Segment segment : segments) {
                if (segment.shared()) return segment.carpoolLink();
            }
            return null;
        }

        public int minutes() {
            int sum = 0;
            for (Segment segment : segments) sum += segment.minutes();
            return sum;
        }

        public int quote(int partySize) {
            int sum = 0;
            for (Segment segment : segments) sum += segment.perPerson(partySize);
            return sum;
        }

        public String quoteDetails(int partySize) {
            List<String> lines = new ArrayList<>();
            for (Segment segment : segments) {
                lines.add(segment.mode() + " · " + segment.description() + " · "
                        + segment.minutes() + " 分钟 · " + Fare.yuan(segment.perPerson(partySize)) + "/人");
            }
            return String.join("\n", lines);
        }
    }

    private static final List<Place> PLACES = Collections.unmodifiableList(Arrays.asList(
            new Place("west", "北京西站", "交通枢纽", "丰台 · 莲花池",
                    "莲花池东路一带", "适合周末返乡或接送同学。发起拼车前，可以约在同一侧站前广场下车。"),
            new Place("garden", "北京园博园", "公园", "丰台 · 永定河",
                    "长辛店镇射击场路一带", "园区适合散步、看园林和拍照。结伴出游时，可先约定到达的园区入口。"),
            new Place("books", "首都图书馆", "文化场馆", "朝阳 · 华威桥",
                    "东三环南路一带", "适合借阅、查资料或自习。周末结伴前往，可以在馆外安排会合。"),
            new Place("mall", "荟聚购物中心", "商圈", "大兴 · 西红门",
                    "西红门镇欣宁街一带", "可安排聚餐或采购。携带较多物品时，可以比较打车分摊和公共交通。"),
            new Place("museum", "北京汽车博物馆", "文化场馆", "丰台 · 科技园",
                    "南四环西路一带", "适合安排半日参观。对汽车技术和交通发展感兴趣的同学可以组队前往。"),
            new Place("fangshan-tianjie", "房山天街", "商圈", "房山 · 良乡",
                    "拱辰北大街与管委路交汇处", "下课后可以约同学吃饭、喝东西，在商场入口碰头。"),
            new Place("summer-palace", "颐和园", "公园", "海淀 · 青龙桥",
                    "颐和园北宫门", "从北宫门入园，可以留半天去昆明湖边走走。"),
            new Place("palace-museum", "故宫", "文化场馆", "东城 · 景山前街",
                    "故宫博物院午门入口", "提前预约参观，和同学约在午门附近碰头。")
    ));

    private static final List<Route> ROUTES = Collections.unmodifiableList(Arrays.asList(
            route("west-transfer", "west", "地铁 + 打车",
                    transit("地铁", ORIGIN + " → " + LIULIQIAO.name(), 24, 600),
                    taxi(LIULIQIAO.id(), "west", "北京西站", 18, 3000)),
            route("west-transit", "west", "公共交通",
                    transit("公交", "丰台校区 → 地铁站", 16, 200),
                    transit("地铁", "地铁站 → 北京西站", 36, 500)),
            route("garden-transit", "garden", "公交 + 地铁",
                    transit("公交", "丰台校区 → 换乘点", 17, 200),
                    transit("地铁", "换乘点 → 园博园站", 37, 500),
                    transit("步行", "园博园站 → 园区入口", 9, 0)),
            route("garden-taxi", "garden", "直达打车", taxi(CAMPUS_ID, "garden", "园博园入口", 38, 6200)),
            route("books-transit", "books", "公共交通",
                    transit("地铁", "丰台校区附近 → 华威桥一带", 46, 600),
                    transit("步行", "下车点 → 首都图书馆", 10, 0)),
            route("books-taxi", "books", "直达打车", taxi(CAMPUS_ID, "books", "首都图书馆", 44, 7600)),
            route("mall-transit", "mall", "公交 + 地铁",
                    transit("公交", "丰台校区 → 换乘点", 15, 200),
                    transit("地铁", "换乘点 → 西红门站", 29, 500)),
            route("mall-taxi", "mall", "直达打车", taxi(CAMPUS_ID, "mall", "荟聚购物中心", 31, 5100)),
            route("museum-transit", "museum", "公共交通",
                    transit("公交", "丰台校区 → 科技园一带", 26, 200),
                    transit("步行", "下车点 → 汽车博物馆", 12, 0)),
            route("museum-taxi", "museum", "直达打车", taxi(CAMPUS_ID, "museum", "汽车博物馆", 20, 3500)),
            route("fangshan-tianjie-taxi", "fangshan-tianjie", "直达打车",
                    taxi(CAMPUS_ID, "fangshan-tianjie", "房山天街", 28, 4200)),
            route("summer-palace-transit", "summer-palace", "接驳 + 地铁",
                    transit("接驳", "丰台校区 → 张郭庄站", 25, 3500),
                    transit("地铁", "14号线 → 七里庄换9号线 → 国家图书馆换4号线 → 北宫门", 62, 700),
                    transit("步行", "北宫门站 → 颐和园北宫门", 5, 0)),
            route("summer-palace-taxi", "summer-palace", "直达打车",
                    taxi(CAMPUS_ID, "summer-palace", "颐和园北宫门", 55, 9800)),
            route("palace-museum-transit", "palace-museum", "接驳 + 地铁",
                    transit("接驳", "丰台校区 → 张郭庄站", 25, 3500),
                    transit("地铁", "14号线 → 七里庄换9号线 → 军事博物馆换1号线 → 天安门东", 53, 600),
                    transit("步行", "天安门东站 → 午门（按当日现场指引步行）", 20, 0))
    ));

    private Catalog() {}

    public static List<Place> places() {
        return PLACES;
    }

    public static List<Place> ridePlaces() {
        List<Place> options = new ArrayList<>(PLACES);
        options.add(0, CAMPUS);
        options.add(LIULIQIAO);
        return Collections.unmodifiableList(options);
    }

    public static Place ridePlace(String id) {
        if (CAMPUS_ID.equals(id)) return CAMPUS;
        if (LIULIQIAO.id().equals(id)) return LIULIQIAO;
        return place(id);
    }

    public static List<Place> findPlaces(String keyword, String category) {
        String query = keyword == null ? "" : keyword.trim();
        List<Place> matches = new ArrayList<>();
        for (Place place : PLACES) {
            boolean matchesQuery = place.name().contains(query) || place.area().contains(query)
                    || place.address().contains(query);
            if ((category == null || category.equals(place.category())) && matchesQuery) {
                matches.add(place);
            }
        }
        return matches;
    }

    public static Place place(String id) {
        for (Place place : PLACES) {
            if (place.id().equals(id)) return place;
        }
        throw new RuleViolation("没有找到这个地点。");
    }

    public static List<Route> getRoutes(String placeId) {
        place(placeId);
        List<Route> matches = new ArrayList<>();
        for (Route route : ROUTES) {
            if (route.placeId().equals(placeId)) matches.add(route);
        }
        return matches;
    }

    public static Route route(String routeId) {
        for (Route route : ROUTES) {
            if (route.id().equals(routeId)) return route;
        }
        throw new RuleViolation("请先选择一条路线。");
    }

    private static Route route(String id, String placeId, String name, Segment... segments) {
        return new Route(id, placeId, name, Collections.unmodifiableList(Arrays.asList(segments)));
    }

    private static Segment transit(String mode, String description, int minutes, int cents) {
        return new Segment(mode, description, minutes, cents, null);
    }

    private static Segment taxi(String originId, String placeId, String dropOff, int minutes, int cents) {
        String description = ridePlace(originId).name() + " → " + dropOff;
        return new Segment("打车", description, minutes, cents, new RideRouteLink(originId, placeId));
    }
}
