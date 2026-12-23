package com.example.agent.a13;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 多模态消息的最小构造器：把文本 + 图片编码为 OpenAI 兼容的 content parts
 * （text / image_url data URL），用于说明图文输入协议与普通文本消息的差异。
 * 不发起任何网络请求，也不代表支持所有厂商的视觉/音频/PDF part 形状。
 */
public final class MultimodalContent {

    public enum Detail {
        AUTO("auto"), LOW("low"), HIGH("high");

        private final String wire;

        Detail(String wire) {
            this.wire = wire;
        }

        public String wire() {
            return wire;
        }
    }

    private static final Set<String> IMAGE_TYPES =
            Set.of("image/png", "image/jpeg", "image/webp", "image/gif");
    private static final int MAX_DECODED_BYTES = 5 * 1024 * 1024;

    public record ImagePart(String mediaType, String base64Data, Detail detail) {

        public ImagePart {
            if (mediaType == null || !IMAGE_TYPES.contains(mediaType)) {
                throw new IllegalArgumentException("仅支持 image/png、image/jpeg、image/webp、image/gif");
            }
            if (base64Data == null || base64Data.isBlank()) {
                throw new IllegalArgumentException("base64Data 不能为空");
            }
            Objects.requireNonNull(detail, "detail");
            byte[] decoded;
            try {
                decoded = Base64.getDecoder().decode(base64Data);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("base64Data 不是合法 Base64", e);
            }
            if (decoded.length == 0 || decoded.length > MAX_DECODED_BYTES) {
                throw new IllegalArgumentException("图片解码后大小必须在 1.." + MAX_DECODED_BYTES + " 字节之间");
            }
        }

        public static ImagePart of(String mediaType, String base64Data) {
            return new ImagePart(mediaType, base64Data, Detail.AUTO);
        }

        public String dataUrl() {
            return "data:" + mediaType + ";base64," + base64Data;
        }
    }

    private MultimodalContent() {
    }

    /** 构造 OpenAI Chat Completions 风格的 content 数组（文本在前，图片在后）。 */
    public static ArrayNode contentArray(ObjectMapper mapper, String text, List<ImagePart> images) {
        Objects.requireNonNull(mapper, "mapper");
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("text 不能为空");
        }
        Objects.requireNonNull(images, "images");
        ArrayNode content = mapper.createArrayNode();
        ObjectNode textPart = content.addObject();
        textPart.put("type", "text");
        textPart.put("text", text);
        for (ImagePart image : images) {
            Objects.requireNonNull(image, "image");
            ObjectNode imagePart = content.addObject();
            imagePart.put("type", "image_url");
            ObjectNode imageUrl = imagePart.putObject("image_url");
            imageUrl.put("url", image.dataUrl());
            imageUrl.put("detail", image.detail().wire());
        }
        return content;
    }

    /** user 角色多模态消息：{role:"user", content:[...]}。 */
    public static ObjectNode userMessage(ObjectMapper mapper, String text, List<ImagePart> images) {
        ObjectNode message = mapper.createObjectNode();
        message.put("role", "user");
        message.set("content", contentArray(mapper, text, images));
        return message;
    }
}
