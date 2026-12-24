package com.roguelike.demo;

import com.roguelike.core.shop.MerchantCatalog.Kind;
import com.roguelike.ui.Expedition;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.stage.Stage;
import java.util.HashSet;

public final class Play extends Application {
    private long seed;

    @Override public void start(Stage stage) throws Exception {
        var args = getParameters().getNamed();
        seed = Long.parseLong(args.getOrDefault("seed","87"));
        String output = args.getOrDefault("screens","");
        open(stage,output);
    }

    private void open(Stage stage,String output) {
        DemoRun run = new DemoRun(seed++);
        Expedition view = new Expedition(run.map,run.cards,run.shop,run.rest,run,() -> open(stage,""));
        Scene scene = new Scene(view,1200,800);
        var held = new HashSet<KeyCode>();
        scene.setOnKeyPressed(e -> {
            if (held.add(e.getCode())) {
                if (e.getCode()==KeyCode.DIGIT1) view.usePotion(Kind.HP);
                if (e.getCode()==KeyCode.DIGIT2) view.usePotion(Kind.MANA);
            }
        });
        scene.setOnKeyReleased(e -> held.remove(e.getCode()));
        stage.setTitle("星界远征   /   D 交互演示   ·   模拟战斗与资源   ·   "+(seed-1));
        stage.setScene(scene);
        stage.show();
        if (!output.isBlank()) {
            new Tour(view,run,output).play();
            stage.close();
        }
    }
    public static void main(String[] args) { launch(args); }
}
