package com.example.reviewsensebackend.ingestion.storage;

import java.util.UUID;

public final class StorageKeys {

    private StorageKeys() {
    }

    /**
     * Strips directory components and unsafe characters so the name is safe for an object key.
     */
    public static String sanitizeFilename(String originalFilename) {
        if (originalFilename == null) {
            return "file";
        }
        String name = originalFilename.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        StringBuilder cleaned = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (Character.isISOControl(c)) {
                continue;
            }
            if ((c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '.' || c == '_' || c == '-') {
                cleaned.append(c);
            } else {
                cleaned.append('_');
            }
        }
        name = cleaned.toString().replaceAll("_+", "_");
        name = name.replace("..", "_");
        while (name.startsWith(".")) {
            name = name.substring(1);
        }
        name = name.trim();
        if (name.isEmpty()) {
            return "file";
        }
        if (name.length() > 200) {
            name = name.substring(name.length() - 200);
        }
        int dot = name.indexOf('.');
        String baseName = (dot >= 0 ? name.substring(0, dot) : name).toLowerCase(java.util.Locale.ROOT);
        if (baseName.matches("(con|prn|aux|nul|com[1-9]|lpt[1-9])")) {
            name = "_" + name;
        }
        return name;
    }

    public static String objectKey(UUID tenantId, UUID sourceId, UUID fileId, String sanitizedFilename) {
        return "tenants/" + tenantId
                + "/sources/" + sourceId
                + "/uploads/" + fileId
                + "/" + sanitizedFilename;
    }
}
