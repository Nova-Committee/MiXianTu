package com.iafenvoy.mxt.screen.aui;

import com.iafenvoy.mxt.MiXianTu;
import com.sighs.apricityui.init.Document;
import com.sighs.apricityui.init.Element;
import com.sighs.apricityui.loader.ClientLoader;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

final class AuiOrnaments {
    private static final Pattern NAME = Pattern.compile("[a-z-]+");
    private static final List<String> CORNERS = List.of("top-left", "top-right", "bottom-left", "bottom-right");

    private AuiOrnaments() {
    }

    static void mount(Document document) {
        Map<String, String> shapes = new HashMap<>();
        for (Element panel : document.querySelectorAll(".panel")) {
            if (panel.getChildren().stream().anyMatch(child -> child.getClassList().contains("mxt-corner"))) continue;
            String corner = shapes.computeIfAbsent("corner", AuiOrnaments::read);
            if (corner.isEmpty()) break;
            for (String position : CORNERS) {
                Element ornament = new Element(document, "div");
                ornament.setAttribute("class", "mxt-ornament mxt-corner " + position);
                ornament.setInnerHTML(corner);
                panel.insertBefore(ornament, panel.getFirstChild());
            }
        }
        for (Element ornament : document.querySelectorAll("[data-mxt-ornament]")) {
            String name = ornament.getAttribute("data-mxt-ornament");
            if (!NAME.matcher(name).matches() || ornament.hasChildNodes()) continue;
            ornament.setInnerHTML(shapes.computeIfAbsent(name, AuiOrnaments::read));
        }
    }

    private static String read(String name) {
        String path = AuiPages.COMMON + "/ornaments/" + name + ".svg";
        try (InputStream input = openResource(path)) {
            if (input != null) return new String(input.readAllBytes(), StandardCharsets.UTF_8);
            MiXianTu.LOGGER.warn("Missing AUI ornament {}", path);
        } catch (IOException exception) {
            MiXianTu.LOGGER.warn("Could not read AUI ornament {}", path, exception);
        }
        return "";
    }

    private static InputStream openResource(String path) {
        InputStream override = ClientLoader.getResourceStream(path);
        return override != null ? override : MiXianTu.class.getResourceAsStream("/assets/apricityui/apricity/" + path);
    }
}
