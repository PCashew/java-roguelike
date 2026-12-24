package com.roguelike.demo;

import com.roguelike.ui.Expedition;
import javafx.scene.control.Button;
import javafx.scene.image.PixelFormat;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;

/** 固定种子 87，实际触发 JavaFX 按钮并保存场景快照。 */
final class Tour {
    private final Expedition view;
    private final DemoRun run;
    private final File dir;
    private int clicks;
    Tour(Expedition view,DemoRun run,String path) {
        this.view = view;
        this.run = run;
        dir = new File(path);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException(path);
    }
    private void layout() {
        view.applyCss();
        view.layout();
    }
    private Button find(String prefix) {
        layout();
        return view.lookupAll(".button").stream().map(Button.class::cast)
            .filter(b -> b.getText().startsWith(prefix) && !b.isDisabled()).findFirst()
            .orElseThrow(() -> new AssertionError("Step "+clicks+" missing "+prefix+" at "+run.map.getSnapshot().currentRoom()));
    }
    private void click(String... names) {
        for (String name : names) {
            Button b = name.startsWith("#") ? (Button)view.lookup(name) : find(name);
            if (b==null || b.isDisabled()) throw new AssertionError(name);
            b.fire();
            clicks++;
        }
    }
    private void shot(String name) {
        layout();
        var image = view.snapshot(null,null);
        int w=(int)image.getWidth(), h=(int)image.getHeight();
        BufferedImage result = new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((java.awt.image.DataBufferInt)result.getRaster().getDataBuffer()).getData();
        image.getPixelReader().getPixels(0,0,w,h,PixelFormat.getIntArgbInstance(),pixels,0,w);
        try { ImageIO.write(result,"png",new File(dir,name+".png")); }
        catch (IOException e) { throw new UncheckedIOException(e); }
        System.out.println(name+"  "+w+"x"+h);
    }
    void play() {
        click("继续准备");
        shot("01-primary");
        click("镶嵌毒","镶嵌火","勾选","✓ 已勾选","勾选");
        shot("02-challenge");
        click("确认挑战","模拟清场","#room2","模拟清场","#room4","模拟清场","#room6","靠近篝火");
        shot("03-rest");
        click("进入冥想","火");
        shot("04-meditation");
        click("取消","搜寻","#room5","模拟清场","#room3","打开铁匠铺","＋");
        shot("05-smith");
        click("关闭","打开铁匠铺","结算","结束并切换至弓","结束并切换至剑","刻印重铸","电");
        shot("06-reforge");
        click("取消","刻印重铸","电","关闭","打开铁匠铺","刻印重铸","电");
        if (run.getGold()!=135) throw new AssertionError("Cancelled reforge charged");
        click("确认支付","结束交互","#room5","#room6");
        shot("07-map");
        click("使用传送门");
        shot("08-secondary");
        click("镶嵌火","镶嵌物理","五芒星");
        shot("09-pentagram");
        click("关闭","五芒星","选择","模拟清场","#room2","模拟清场","#room4","靠近篝火","休整","#room6","拜访行商");
        shot("10-merchant");
        click("购买  20","购买  15","关闭","拜访行商","1  红药");
        shot("11-potions");
        if (run.shop.getPotionCount(com.roguelike.core.shop.MerchantCatalog.Kind.HP)!=0
                || run.getGold()!=138) throw new AssertionError("Potion transaction");
        click("购买  60","购买  60");
        if (run.getGold()!=18) throw new AssertionError("Strategy purchase");
        for (int i=0;i<5;i++) click("购买  20");
        shot("12-prompt");
        click("取消挑衅");
        for (int i=0;i<5;i++) click("购买  20");
        click("确认挑衅","模拟清场","行商策略球");
        shot("13-orb");
        click("选择","使用传送门","模拟清场","#room2","拜访行商");
        shot("14-closed");
        click("结束交易","#room5","模拟清场","#room6","模拟清场");
        if (!run.map.getSnapshot().actCompleted()) throw new AssertionError("Boss not cleared");
        shot("15-finale");
        System.out.println("UI tour passed: "+clicks+" actions");
    }
}
