package ru.mcs.genus.pivot.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public class MtRecord {

    public static final int SLOTS = 50;

    private int orgId;
    private UUID guid;
    private int objId;
    private Integer rtId;
    private String name;
    private boolean priv;
    private final String[] values = new String[SLOTS];
    private Map<String, Object> sourcesMeta = new LinkedHashMap<>();

    public int getOrgId() { return orgId; }
    public void setOrgId(int orgId) { this.orgId = orgId; }

    public UUID getGuid() { return guid; }
    public void setGuid(UUID guid) { this.guid = guid; }

    public int getObjId() { return objId; }
    public void setObjId(int objId) { this.objId = objId; }

    public Integer getRtId() { return rtId; }
    public void setRtId(Integer rtId) { this.rtId = rtId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public boolean isPriv() { return priv; }
    public void setPriv(boolean priv) { this.priv = priv; }

    public Map<String, Object> getSourcesMeta() { return sourcesMeta; }
    public void setSourcesMeta(Map<String, Object> sourcesMeta) { this.sourcesMeta = sourcesMeta; }

    public String getValue(int slot) {
        return values[slot];
    }

    public void setValue(int slot, String value) {
        values[slot] = value;
    }
}
