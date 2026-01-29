package com.sylsatra.jmvworldborder.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import journeymap.client.texture.TextureCache;
import journeymap.client.ui.fullscreen.Fullscreen;
import journeymap.client.ui.minimap.MiniMap;
import journeymap.client.waypoint.Waypoint;
import journeymap.client.waypoint.WaypointStore;
import journeymap.common.Journeymap;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

public final class JmvWaypointClientHandler {
    private JmvWaypointClientHandler() {
    }

    public static void handleWaypointAction(List<String> waypointJsons, String action, boolean announce) {
        if (waypointJsons == null || waypointJsons.isEmpty() || action == null) {
            return;
        }

        try {
            Journeymap.getLogger().info("[jmvwp] Received waypoint action '{}' payloadCount={} announce={}", action, waypointJsons.size(), announce);
        } catch (Throwable ignored) {
        }

        MutableComponent message = null;

        try {
            if ("create".equalsIgnoreCase(action)) {
                for (String waypointJson : waypointJsons) {
                    try {
                        Waypoint clientWaypoint = Waypoint.fromString(waypointJson);
                        String iconString = extractString(waypointJson, "icon");
                        if (iconString != null) {
                            ResourceLocation icon = ResourceLocation.tryParse(iconString);
                            if (icon != null) {
                                try {
                                    Minecraft mc = Minecraft.getInstance();
                                    boolean exists = mc != null && mc.getResourceManager() != null && mc.getResourceManager().getResource(icon).isPresent();
                                    if (exists) {
                                        clientWaypoint.setIcon(icon);
                                    }
                                } catch (Throwable ignored) {
                                }
                            }
                        }
                        if (clientWaypoint.getIcon() != null && "waypoint-normal.png".equals(clientWaypoint.getIcon().getPath())) {
                            clientWaypoint.setIcon(TextureCache.Waypoint);
                        }
                        if (Waypoint.Origin.EXTERNAL_FORCE.getValue().equals(clientWaypoint.getOrigin())) {
                            clientWaypoint.setPersistent(false);
                        }
                        WaypointStore.INSTANCE.save(clientWaypoint, false);
                    } catch (Throwable t) {
                        Journeymap.getLogger().error("[jmvwp] Failed to process/save waypoint JSON: " + waypointJson, t);
                    }
                }
                Fullscreen.state().requireRefresh();
                MiniMap.state().requireRefresh();

                if (waypointJsons.size() == 1) {
                    Waypoint clientWaypoint = Waypoint.fromString(waypointJsons.get(0));
                    message = Component.translatable("jm.common.waypoint.create_packet", clientWaypoint.getPrettyName(), clientWaypoint.getX(), clientWaypoint.getY(), clientWaypoint.getZ(), clientWaypoint.getDimensions());
                } else {
                    message = Component.literal("Created " + waypointJsons.size() + " waypoints.");
                }
            } else if ("delete".equalsIgnoreCase(action)) {
                int deleted = 0;
                for (String payloadJson : waypointJsons) {
                    String id = extractString(payloadJson, "id");
                    if (id != null) {
                        Waypoint wp = WaypointStore.INSTANCE.get(id);
                        if (wp != null) {
                            WaypointStore.INSTANCE.remove(wp, true);
                            deleted++;
                            continue;
                        }
                    }
                    String name = extractString(payloadJson, "name");
                    String origin = extractString(payloadJson, "origin");
                    Integer hintX = extractInt(payloadJson, "x");
                    Integer hintY = extractInt(payloadJson, "y");
                    Integer hintZ = extractInt(payloadJson, "z");
                    String hintDim = extractString(payloadJson, "dim");
                    if (name == null || origin == null) {
                        continue;
                    }
                    if (!Waypoint.Origin.getValues().contains(origin)) {
                        continue;
                    }

                    ArrayList<Waypoint> matches = new ArrayList<>();
                    for (Waypoint wp : new ArrayList<>(WaypointStore.INSTANCE.getAll())) {
                        if (!name.equalsIgnoreCase(wp.getName())) {
                            continue;
                        }
                        if (!origin.equals(wp.getOrigin())) {
                            continue;
                        }
                        if (hintDim != null && (wp.getDimensions() == null || !wp.getDimensions().contains(hintDim))) {
                            continue;
                        }
                        matches.add(wp);
                    }
                    if (matches.isEmpty()) {
                        continue;
                    }

                    if (hintX != null && hintY != null && hintZ != null) {
                        Waypoint closest = null;
                        long best = Long.MAX_VALUE;
                        for (Waypoint wp : matches) {
                            long dx = (long) wp.getX() - hintX;
                            long dy = (long) wp.getY() - hintY;
                            long dz = (long) wp.getZ() - hintZ;
                            long dist2 = dx * dx + dy * dy + dz * dz;
                            if (dist2 < best) {
                                best = dist2;
                                closest = wp;
                            }
                        }
                        if (closest != null) {
                            WaypointStore.INSTANCE.remove(closest, true);
                            deleted++;
                        }
                    } else {
                        for (Waypoint wp : matches) {
                            WaypointStore.INSTANCE.remove(wp, true);
                            deleted++;
                        }
                    }
                }
                Fullscreen.state().requireRefresh();
                MiniMap.state().requireRefresh();
                message = Component.literal("Deleted " + deleted + " waypoints.");
            } else {
                Journeymap.getLogger().warn("Invalid waypoint action '{}'", action);
                return;
            }

            if (announce && message != null) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.gui != null) {
                    mc.gui.getChat().addMessage(message);
                }
            }
            if (message != null) {
                Journeymap.getLogger().info(message.getString());
            }
        } catch (Throwable t) {
            Journeymap.getLogger().error("Failed to handle waypoint action '{}' with payloads: {}", action, waypointJsons, t);
            try {
                Minecraft mc = Minecraft.getInstance();
                if (mc.gui != null) {
                    mc.gui.getChat().addMessage(Component.literal("[jmvwp] ERROR handling waypoint action '" + action + "' (check latest.log)."));
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static String extractString(String json, String key) {
        if (json == null || key == null) {
            return null;
        }
        try {
            JsonElement element = JsonParser.parseString(json);
            if (!element.isJsonObject()) {
                return null;
            }
            JsonObject obj = element.getAsJsonObject();
            JsonElement value = obj.get(key);
            if (value == null || !value.isJsonPrimitive()) {
                return null;
            }
            return value.getAsString();
        } catch (Exception e) {
            return null;
        }
    }

    private static Integer extractInt(String json, String key) {
        if (json == null || key == null) {
            return null;
        }
        try {
            JsonElement element = JsonParser.parseString(json);
            if (!element.isJsonObject()) {
                return null;
            }
            JsonObject obj = element.getAsJsonObject();
            JsonElement value = obj.get(key);
            if (value == null || !value.isJsonPrimitive()) {
                return null;
            }
            return value.getAsInt();
        } catch (Exception e) {
            return null;
        }
    }
}
