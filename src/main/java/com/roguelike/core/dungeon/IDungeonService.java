package com.roguelike.core.dungeon;

import com.roguelike.core.common.ActionResult;

public interface IDungeonService {
    void initAct(int actNumber);
    DungeonSnapshot getSnapshot();
    ActionResult enterRoom(RoomRef target);
    boolean isDoorsLocked();
    ActionResult onRoomCleared(RoomRef room);
    ActionResult onRoomEventOpened(RoomRef room, RoomEventType eventType);
    ActionResult onRoomEventCompleted(RoomRef room, RoomEventType eventType);
    boolean isPortalOpen();
    ActionResult useFinalPortal(RoomRef room);
}
