package com.gtq.autosolver;

import android.graphics.Rect;

public class UiNode {
    public String text = "";
    public String cls = "";
    public String pkg = "";
    public boolean clickable = false;
    public boolean editable = false;
    public boolean focused = false;
    public Rect bounds = new Rect();

    public UiNode() {}

    public UiNode(String text, Rect bounds, boolean clickable, String cls, String pkg) {
        this.text = text == null ? "" : text;
        this.bounds = bounds == null ? new Rect() : bounds;
        this.clickable = clickable;
        this.cls = cls == null ? "" : cls;
        this.pkg = pkg == null ? "" : pkg;
    }
}
