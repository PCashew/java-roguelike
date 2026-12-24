package com.roguelike.ui;

import com.roguelike.core.common.*;
import com.roguelike.core.dungeon.*;
import com.roguelike.core.shop.*;
import com.roguelike.core.shop.MerchantCatalog.Kind;
import com.roguelike.core.strategy.*;
import com.roguelike.core.weapon.*;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.Line;
import java.util.*;
import java.math.BigDecimal;

/** 每局创建一份。同步宿主须与业务服务在同一线程运行。 */
public final class Expedition extends BorderPane {
    public interface Host {
        String label();
        WeaponKind weapon();
        void switchTo(WeaponKind kind);
        void entered(Room room);
        ElementType getInscription(WeaponKind weapon, int slot);
        default boolean demoBattle() { return false; }
        default ActionResult clear(RoomRef room) { throw new UnsupportedOperationException(); }
        default Node battleView() { return null; }
        default void onBattleReady(Room room) {}
        StrategyOffer orb();
        PlayerResourceSnapshot getResourceSnapshot();
    }

    private final IDungeonService map;
    private final StrategyOfferGenerator cards;
    private final IShopAndSmithService shop;
    private final RestRoomService rest;
    private final Host host;
    private final Runnable restart;
    private final VBox body = new VBox(12);
    private final VBox side = new VBox(12);
    private final Label feedback = text("", "note");
    private final ScrollPane scroll = new ScrollPane(body);
    private Runnable page = this::home;
    private boolean stopped;
    private final Set<String> selected = new HashSet<>();

    public Expedition(IDungeonService map, StrategyOfferGenerator cards, IShopAndSmithService shop,
                      RestRoomService rest, Host host, Runnable restart) {
        this.map = map;
        this.cards = cards;
        this.shop = shop;
        this.rest = rest;
        this.host = host;
        this.restart = restart;
        getStylesheets().add(Objects.requireNonNull(getClass().getResource("/ui/expedition.css")).toExternalForm());
        getStyleClass().add("expedition");
        scroll.setFitToWidth(true);
        side.setPrefWidth(325);
        side.setMinWidth(325);
        body.setPadding(new Insets(4,16,12,0));
        setCenter(scroll);
        ScrollPane rail = new ScrollPane(side);
        rail.setPrefWidth(341);
        rail.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        setRight(rail);
        setBottom(feedback);
        feedback.setMaxWidth(Double.MAX_VALUE);
        feedback.setText(host.label());
        refresh();
    }

    private static Label text(String s, String style) {
        Label label = new Label(s);
        label.getStyleClass().add(style);
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        return label;
    }
    private static HBox row(Node... nodes) {
        var r = new HBox(10, nodes);
        r.setAlignment(Pos.CENTER_LEFT);
        return r;
    }
    private static VBox tile(Node... nodes) {
        var box = new VBox(8, nodes);
        box.getStyleClass().add("tile");
        return box;
    }
    private static Region space() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        return r;
    }
    private Button button(String title, Runnable action) {
        var b = new Button(title);
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.setOnAction(e -> run(action));
        return b;
    }
    private Button primary(String title, boolean enabled, Runnable action) {
        var b = button(title, action);
        b.getStyleClass().add("primary");
        b.setDisable(!enabled);
        return b;
    }
    private void run(Runnable action) {
        if (stopped) return;
        feedback.setText("");
        Runnable previous = page;
        try {
            action.run();
            refresh();
            if (previous != page) scroll.setVvalue(0);
            if (feedback.getText().isEmpty()) feedback.setText(host.label());
        } catch (RuntimeException ex) {
            stopped = true;
            setCenter(text("本局已暂停，请核对资源和交易状态", "title"));
            side.setDisable(true);
            getTop().setDisable(true);
            feedback.setText(ex.toString());
            ex.printStackTrace();
        }
    }
    private boolean result(ActionResult r, String message) {
        String explanation = switch (r.reason()) {
            case "Doors are locked during combat" -> "战斗中无法离开";
            case "Current room is not completed" -> "请先完成当前房间";
            case "Rooms are not adjacent" -> "只能前往有连线的相邻房间";
            case "Potion unavailable" -> "没有可用药水";
            case "Resource full" -> "资源已满，未消耗药水";
            default -> r.reason();
        };
        feedback.setText(r.success() ? message : "操作未完成  ·  " + explanation);
        return r.success();
    }
    private void close() {
        if (shop.getMerchantStatus().visible()) shop.closeMerchant();
        rest.cancelMeditation();
        shop.cancelReforge();
        page = this::home;
    }
    private void title(String tag, String name) {
        body.getChildren().addAll(text(tag,"gold"), row(text(name,"title"),space(),button("关闭",this::close)));
    }
    private static String weapon(WeaponKind w) { return w == WeaponKind.SWORD ? "剑" : "弓"; }
    private static String element(ElementType e) {
        if (e == null) return "未解锁";
        return switch (e) { case POISON -> "毒"; case FIRE -> "火"; case ELECTRIC -> "电"; case PHYSICAL -> "物理"; };
    }
    private static String type(RoomType t) {
        return switch (t) {
            case COMBAT -> "战斗"; case ELITE -> "精英"; case SMITH -> "铁匠";
            case REST -> "篝火"; case SHOP -> "行商"; case BOSS -> "首领";
        };
    }
    private static String number(BigDecimal n) { return n.stripTrailingZeros().toPlainString(); }
    private static Room current(DungeonSnapshot s) {
        return s.map().getRoom(s.currentStage(), s.currentRoom().roomIndex());
    }
    public void refresh() {
        if (stopped) return;
        var s = map.getSnapshot();
        var res = host.getResourceSnapshot();
        var head = row(text("✦   星 界 远 征", "brand"), space(),
            text("生命  "+number(res.hp())+" / "+number(res.maxHp()),"red"),
            text("法力  "+number(res.mana())+" / "+number(res.maxMana()),"blue"),
            text("金币  "+shop.getGold(),"gold"),
            button("1  红药 × "+shop.getPotionCount(Kind.HP), () -> drink(Kind.HP)),
            button("2  蓝药 × "+shop.getPotionCount(Kind.MANA), () -> drink(Kind.MANA)),
            button("新局", () -> { close(); page = this::newRun; }));
        head.setPadding(new Insets(0,0,20,0));
        setTop(head);
        side.getChildren().setAll(tile(row(text("ROUTE  A    /    0"+s.currentStage(),"gold"),space(),
            text(s.doorsLocked() ? "战斗封门" : "房间 "+s.currentRoom().roomIndex(),"heading")),
            topology(s), text("金色  当前     青色 ✓  已完成     灰色  未探索","muted"),
            primary("使用传送门",s.portalOpen(),() -> travel(null))));
        var gear = tile(row(text("当前武器   "+weapon(host.weapon()),"heading"),space(),
            button("切换武器", () -> host.switchTo(host.weapon()==WeaponKind.SWORD ? WeaponKind.BOW : WeaponKind.SWORD))));
        for (var w : WeaponKind.values()) {
            var active = cards.getActiveSynergy(w);
            var pending = cards.getPendingSynergy(w);
            String slots = element(host.getInscription(w,0))+" / "+element(host.getInscription(w,1));
            gear.getChildren().add(text(weapon(w)+"   "+slots+"   ·   "+(active != null ? "激活 "+link(active)
                : pending != null ? "保底 "+link(pending) : "暂无联动"),"muted"));
        }
        side.getChildren().add(gear);
        var rewards = tile(text("待选奖励   /   "+s.pendingEliteRewards().size(),"gold"));
        s.pendingEliteRewards().forEach((ref,id) -> rewards.getChildren().add(button("五芒星  "+ref.stage()+"-"+ref.roomIndex(),
            () -> openOffer(cards.drawPentagramFive(id),id))));
        var orb = host.orb();
        if (orb != null && cards.getOfferStatus(orb)==OfferStatus.OFFERED)
            rewards.getChildren().add(button("行商策略球",() -> openOffer(orb,orb.rewardId())));
        side.getChildren().add(rewards);
        body.getChildren().clear();
        page.run();
    }
    private void newRun() {
        title("RESTART","放弃当前进度？");
        body.getChildren().add(row(primary("确认重新开始",true,restart),button("取消",this::close)));
    }
    public void usePotion(Kind kind) { run(() -> drink(kind)); }
    private void drink(Kind kind) { result(shop.usePotion(kind),"药水已使用"); }
    private Pane topology(DungeonSnapshot s) {
        Pane pane = new Pane();
        int stage = s.currentStage();
        var graph = s.map().getGraph(stage);
        pane.setPrefSize(285,185);
        for (var pos : graph.getPositions()) for (int other : graph.getNeighbors(pos.id())) {
            if (other <= pos.id()) continue;
            var end = graph.getPosition(other);
            Line line = new Line(43+100*pos.x(),22+68*pos.y(),43+100*end.x(),22+68*end.y());
            line.getStyleClass().add("edge");
            pane.getChildren().add(line);
        }
        for (var pos : graph.getPositions()) {
            RoomRef ref = new RoomRef(stage,pos.id());
            var state = s.states().get(ref);
            String caption = pos.id()+" "+type(s.map().getRoom(stage,pos.id()).type())+(state.completed()?" ✓":"");
            Button b = button(caption, () -> travel(ref));
            b.setId("room"+pos.id());
            b.getStyleClass().add(ref.equals(s.currentRoom())?"current":state.visited()?"visited":"unknown");
            b.setPrefSize(86,44);
            b.relocate(100*pos.x(),68*pos.y());
            pane.getChildren().add(b);
        }
        return pane;
    }
    private void travel(RoomRef to) {
        var before = map.getSnapshot().currentRoom();
        if (before.equals(to)) { close(); return; }
        var r = to == null ? map.useFinalPortal(before) : map.enterRoom(to);
        if (result(r,"已抵达新房间")) {
            shop.onMerchantRoomLeft(before);
            close();
            host.entered(current(map.getSnapshot()));
            if (!cards.inscriptions().readyForBattle()) page = this::choose;
        }
    }
    private void home() {
        var s = map.getSnapshot();
        var room = current(s);
        boolean fight = shop.getMerchantStatus().state()==MerchantState.FIGHTING;
        String name = s.actCompleted()?"远征完成":fight?"行商之怒":type(room.type())+"房";
        body.getChildren().addAll(text("FLOOR   0"+room.stage()+"     /     ROOM   0"+room.roomIndex(),"gold"),
            text(name,"title"));
        VBox hero = tile(text(s.actCompleted()?"✧":fight?"⚔":switch(room.type()){
            case SHOP -> "⚖"; case REST -> "♨"; case SMITH -> "⚒"; case ELITE -> "✦"; case BOSS -> "♛"; default -> "⚔";
        },"hero"),text(s.actCompleted()?"最终首领已击败":s.doorsLocked()?"房门已封锁":s.currentState().completed()?"已完成 · 点击地图沿连线前进":"等待交互","heading"));
        hero.setPrefHeight(330);
        hero.setAlignment(Pos.CENTER);
        body.getChildren().add(hero);
        if (s.actCompleted()) { hero.getChildren().add(button("再来一局",restart)); return; }
        if (!cards.inscriptions().readyForBattle()) {
            hero.getChildren().add(primary("继续准备",true,() -> page = this::choose));
        } else if (s.doorsLocked()) {
            host.onBattleReady(room);
            Node arena = host.battleView();
            if (arena != null) {
                body.getChildren().remove(hero);
                body.getChildren().add(arena);
                if (host.demoBattle()) {
                    body.getChildren().add(row(
                        text("操控：WASD 移动  |  左键 攻击  |  右键 格挡+战技  |  Space 冲刺  |  Q 切武器  |  1/2 药水", "muted"),
                        space(),
                        button("答辩快进：立即清房", () -> result(host.clear(s.currentRoom()), "清场完成 · 请查看地图和奖励"))
                    ));
                }
            } else if (host.demoBattle()) {
                hero.getChildren().add(primary("模拟清场",true,() -> result(host.clear(s.currentRoom()),"清场完成 · 请查看地图和奖励")));
            }
        } else switch(room.type()) {
            case SMITH -> hero.getChildren().add(button("打开铁匠铺", () -> {
                var old = shop.getBlacksmithPreview();
                smithOpen(old == null ? host.weapon() : old.targetWeapon());
            }));
            case SHOP -> {
                if (shop.getMerchantStatus().state()!=MerchantState.DEFEATED)
                    hero.getChildren().add(button("拜访行商",() -> {
                        if (result(shop.openMerchant(s.currentRoom()),"")) page = this::merchant;
                    }));
            }
            case REST -> {
                if (!s.currentState().completed()) hero.getChildren().add(button("靠近篝火",() -> {
                    if (result(rest.open(s.currentRoom()),"")) page = this::camp;
                }));
            }
            default -> { }
        }
        body.getChildren().add(text("沿右侧地图连线移动。第六房完成后可传送，未选择的五芒星可稍后打开。","muted"));
    }

    private void choose() {
        var flow = cards.inscriptions();
        var phase = flow.phase();
        if (phase == InscriptionSelection.Phase.CHALLENGE) {
            offer(cards.openStartingChallengeOffer());
            return;
        }
        title("INSCRIPTION    /    "+(flow.completedSlots()+1)+"    ·    免费",
            weapon(phase.weapon)+"  ·  选择"+(phase.slot==0?"主":"副")+"刻印");
        body.getChildren().add(text("选择后立即镶嵌。每把武器的主副刻印须不同。","muted"));
        var grid = grid();
        int i = 0;
        var options = flow.choices();
        for (var e : ElementType.values()) {
            if (!options.contains(e)) continue;
            var b = primary("镶嵌"+element(e),true,() -> {
                if (result(flow.select(phase.weapon,phase.slot,e),"刻印已写入") && flow.readyForBattle()) close();
            });
            var box = tile(text(element(e),"glyph"), b);
            box.setAlignment(Pos.CENTER);
            box.setMinHeight(172);
            grid.add(box,i%2,i/2);
            i++;
        }
        body.getChildren().add(grid);
    }
    private GridPane grid() {
        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(12);
        for (int i=0;i<2;i++) {
            ColumnConstraints col = new ColumnConstraints();
            col.setPercentWidth(50);
            grid.getColumnConstraints().add(col);
        }
        return grid;
    }
    private void openOffer(StrategyOffer o, String reward) {
        if (o == null) {
            feedback.setText(Objects.requireNonNullElse(cards.getOfferFailure(reward),"当前无法生成候选，请完成刻印选择后再试"));
            return;
        }
        close();
        page = () -> offer(o);
    }
    private void offer(StrategyOffer o) {
        if (o == null) { title("STRATEGY","暂时无法生成候选"); return; }
        boolean multi = o.source()==StrategySource.STARTING_CHALLENGE;
        boolean normal = o.source()==StrategySource.NORMAL;
        title("STRATEGY    /    固定目标   "+weapon(o.targetWeapon()),
            multi?"开局挑战  ·  可多选":normal?"五芒星  ·  五选一":"行商限定  ·  五选一");
        boolean any = false;
        for (var c : o.cards()) {
            boolean valid = cards.canChooseCard(o,c);
            any |= valid;
            String tag = c.synergyType()!=null ? "联动保底" : List.of("普通","稀有","史诗","传说").get(c.rarity()-1);
            var info = new VBox(4,text(c.name()+"    /    "+tag,"heading"),text(c.description(),"muted"));
            info.setMaxWidth(530);
            HBox.setHgrow(info,Priority.ALWAYS);
            Button pick = primary(!valid?"已失效":multi?(selected.contains(c.id())?"✓ 已勾选":"勾选"):"选择",valid,() -> {
                if (multi) {
                    if (!selected.add(c.id())) selected.remove(c.id());
                } else if (result(cards.selectStrategyCard(o.offerId(),c.id()),"已获得 "+c.name())) close();
            });
            if (multi && !selected.contains(c.id())) pick.getStyleClass().remove("primary");
            body.getChildren().add(tile(row(text(c.id(),"gold"), info,space(),pick)));
        }
        if (multi) body.getChildren().add(row(primary("确认挑战  "+selected.size()+"/5",true,() -> challenge(o,selected)),
            button("跳过挑战",() -> challenge(o,Set.of()))));
        if (normal && !any) body.getChildren().add(primary("全部失效 · 免费重抽",true,
            () -> openOffer(cards.redrawPentagramFive(o.offerId()),o.rewardId())));
    }
    private void challenge(StrategyOffer o, Set<String> ids) {
        if (result(cards.selectStartingChallenges(o.offerId(),ids),"准备完成")) {
            selected.clear();
            close();
        }
    }

    private void merchant() {
        var status = shop.getMerchantStatus();
        title("TRADING POST    /    金币不足   "+status.insufficientGoldCount()+" / 5","星界行商");
        if (status.state()==MerchantState.AWAITING_CONFIRMATION) {
            body.getChildren().add(tile(text("挑衅行商？","title"),
                text("确认将立即开战，本局后续商店将关闭。取消可继续购物。","muted"),
                row(primary("确认挑衅",true,() -> {
                    if (result(shop.triggerMerchantBossFight(),"行商战开始")) close();
                }),button("取消挑衅",() -> result(shop.cancelMerchantBossPrompt(),"已取消")))));
            return;
        }
        if (status.shopsClosed()) body.getChildren().add(text("空商店 · 行商已停止营业","heading"));
        GridPane grid = grid();
        for (var slot : shop.getMerchantShelf()) {
            int n = slot.position()-1;
            if (slot.item()==null) {
                grid.add(tile(text("空货位","muted")),n%2,n/2);
                continue;
            }
            var c = slot.card();
            String detail = c==null ? "购买后放入随身背包" : "★".repeat(c.rarity())+"  "+c.description();
            var buy = primary("购买  "+slot.item().price()+" 金",slot.canAttemptPurchase(),() -> {
                var state = shop.buyMerchantSlot(slot, UUID.randomUUID().toString());
                feedback.setText(switch(state) {
                    case SUCCESS -> "已购买 "+slot.name();
                    case INSUFFICIENT_GOLD -> "金币不足 · 再次尝试将继续累计";
                    case PROMPT_PROVOKE_BOSS, AWAITING_CONFIRMATION -> "行商失去了耐心";
                    default -> "商品不可购买 · "+state;
                });
            });
            grid.add(tile(row(text("0"+slot.position()+"   "+slot.name(),"heading"),space(),text("余 "+slot.remaining(),"gold")),
                text(detail,"muted"),row(buy,text(slot.canBuy()?"":slot.reason(),"red"))),n%2,n/2);
        }
        body.getChildren().addAll(grid,button("结束交易",() -> {
            if (result(shop.finishMerchant(),"已结束交易")) close();
        }));
    }

    private void smithOpen(WeaponKind w) {
        if (result(shop.openBlacksmith(w),"")) page = this::smith;
    }
    private static String panel(WeaponPanel p) {
        return "攻击 %d     攻速 %.2f     暴击 %.1f%%     范围 %.2f".formatted(p.attack(),p.attackSpeed(),100*p.criticalChance(),p.range());
    }
    private void smith() {
        var p = shop.getBlacksmithPreview();
        if (p==null) { title("FORGE","交互已失效"); return; }
        var w = p.targetWeapon();
        title("FORGE    /    强化与专精","铁匠铺  ·  "+weapon(w));
        var other = w==WeaponKind.SWORD ? WeaponKind.BOW : WeaponKind.SWORD;
        body.getChildren().add(row(button("结束并切换至"+weapon(other),() -> {
            if (!shop.getCartItems().isEmpty()) feedback.setText("请先清空或结算购物车");
            else if (result(shop.finishBlacksmith(),"")) smithOpen(other);
        }),button("刻印重铸",() -> forge(false,w,0,null)),space(),
            button("结束交互",() -> {
                if (!shop.getCartItems().isEmpty()) feedback.setText("请先清空或结算购物车");
                else if (result(shop.finishBlacksmith(),"已离开铁匠铺")) close();
            })));
        for (var e : shop.getUpgradeOptions()) {
            var o = e.option();
            String id = o.optionId();
            var minus = button("−",() -> result(shop.previewRemoveUpgrade(id),"已减少"));
            minus.setDisable(e.inCart()==0);
            body.getChildren().add(tile(row(new VBox(text(o.name()+"   "+e.purchased()+" / "+o.limit(),"heading"),
                text(o.effect()+"   "+e.reason(),"muted")),space(),text(o.unitPrice()+" 金","gold"),minus,
                text("× "+e.inCart(),"heading"),primary("＋",e.canAdd(),() -> result(shop.previewAddUpgrade(id),"已加入购物车")))));
        }
        var v = p.weaponPreview();
        if (v!=null && v.valid()) body.getChildren().add(tile(text("当前    "+panel(v.before()),"muted"),text("预览    "+panel(v.after()),"gold")));
        body.getChildren().add(row(primary("结算  "+p.totalCost()+" 金",p.canCommit(),() -> result(shop.commitBlacksmithCart(),"强化已完成")),
            button("清空",shop::cancelBlacksmithCart),text(shop.getCartItems().isEmpty()?"购物车为空":"Insufficient gold".equals(p.reason())?"金币不足":p.reason(),"muted")));
    }

    private void camp() {
        title("CAMP    /    仅可选择一项","休息房");
        var res = host.getResourceSnapshot();
        body.getChildren().addAll(
            tile(text("篝火休整   /   恢复最大生命的 40%，满血不可选","heading"),
                primary("休整",rest.canChoose() && res.hp().compareTo(res.maxHp())<0,() -> {
                    if (result(rest.rest(),"生命已恢复")) close();
                })),
            tile(text("搜寻物资   /   获得 30 金币","heading"),primary("搜寻",rest.canChoose(),() -> {
                if (result(rest.searchSupplies(),"获得 30 金币")) close();
            })),
            tile(text("冥想   /   免费替换一枚已解锁的刻印","heading"),
                primary("进入冥想",rest.canChoose(),() -> forge(true,host.weapon(),0,null))));
    }
    private static String link(SynergyType s) {
        if (s==null) return "—";
        String[] names = s.name().split("_");
        return element(ElementType.valueOf(names[0]))+"＋"+element(ElementType.valueOf(names[1]));
    }
    private String pair(ReforgePreview.Pair p) {
        return element(p.primary())+" + "+element(p.secondary())+"     激活 "+link(p.active())+"     保底 "+link(p.pending());
    }
    private void forge(boolean free, WeaponKind w, int slot, ElementType e) {
        var meditation = free ? rest.previewMeditation(w,slot,e) : null;
        var paid = free ? null : shop.previewReforge(slot,e);
        page = () -> {
            title("INSCRIPTION   /   "+weapon(w)+"   ·   "+(slot==0?"主槽":"副槽"),free?"冥想重铸":"付费重铸");
            var tabs = row(button("主槽",() -> forge(free,w,0,null)),button("副槽",() -> forge(free,w,1,null)));
            if (free) for (var kind : WeaponKind.values()) tabs.getChildren().add(button(weapon(kind),() -> forge(true,kind,slot,null)));
            body.getChildren().add(tabs);
            if (meditation==null && paid==null) body.getChildren().add(text("槽位未解锁或不可用","red"));
            else {
                var choices = free ? meditation.choices() : paid.choices();
                var options = row();
                for (var choice : ElementType.values()) if (choices.contains(choice))
                    options.getChildren().add(button((choice==e?"✓ ":"")+element(choice),() -> forge(free,w,slot,choice)));
                body.getChildren().addAll(tile(text("原刻印    "+pair(free?meditation.before():paid.before()),"muted"),options,
                    text("新刻印    "+pair(free?meditation.after():paid.after()),"gold")),
                    text(free?"确认后消耗本房唯一选择机会":paid.reason(),"red"),
                    primary(free?"确认冥想":"确认支付  "+paid.cost()+" 金",free?meditation.canConfirm():paid.canCommit(),() -> {
                        var r = free ? rest.confirmMeditation(meditation) : shop.confirmReforge(paid);
                        if (result(r,"重铸完成")) {
                            if (free) close(); else page = this::smith;
                        } else forge(free,w,slot,null);
                    }));
            }
            body.getChildren().add(button("取消",() -> {
                if (free) { rest.cancelMeditation(); page = this::camp; }
                else { shop.cancelReforge(); page = this::smith; }
            }));
        };
    }
}
