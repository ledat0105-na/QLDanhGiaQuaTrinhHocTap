package vn.quanlythuctap.api;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Map;

/**
 * Framed binary+JSON TCP protocol shared by all Clients and the single UnifiedSocketServer.
 *
 * Wire format:
 *   [4-byte int MAGIC = 0x514C5454 ("QLTT")]
 *   [4-byte int VERSION = 1]
 *   [4-byte int jsonLength]   (1 .. MAX_JSON_BYTES)
 *   [jsonLength bytes UTF-8 JSON]
 *   [4-byte int binaryLength] (0 .. MAX_BINARY_BYTES)
 *   [binaryLength bytes raw file payload]
 */
public final class SocketProtocol {
    public static final int MAGIC = 0x514C5454; // "QLTT"
    public static final int VERSION = 1;
    public static final int DEFAULT_PORT = 9090;

    public static final int MAX_JSON_BYTES = 16 * 1024 * 1024;   // 16 MB
    public static final int MAX_BINARY_BYTES = 20 * 1024 * 1024; // 20 MB
    public static final int MAX_REQUEST_ID_LEN = 64;
    public static final int MAX_ACTION_LEN = 128;
    public static final int MAX_TOKEN_LEN = 128;
    public static final int MAX_PARAMS = 32;
    public static final int MAX_PARAM_KEY_LEN = 128;
    public static final int MAX_PARAM_VALUE_LEN = 16_384;
    public static final int MAX_FILENAME_LEN = 255;

    public static final ObjectMapper JSON = createMapper();

    private SocketProtocol() {}

    public static ObjectMapper createMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.findAndRegisterModules();
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        return mapper;
    }

    public static void writeRequest(DataOutputStream out, SocketRequest request, byte[] fileBytes) throws IOException {
        validateRequestEnvelope(request, fileBytes);
        writeRawFrame(out, request, fileBytes);
    }

    public static SocketRequest.Frame readRequest(DataInputStream in) throws IOException {
        RawFrame raw = readRawFrame(in, MAX_JSON_BYTES, MAX_BINARY_BYTES);
        SocketRequest request = JSON.readValue(raw.jsonBytes(), SocketRequest.class);
        validateRequestEnvelope(request, raw.binaryBytes());
        return new SocketRequest.Frame(request, raw.binaryBytes());
    }

    public static void writeResponse(DataOutputStream out, SocketResponse response, byte[] fileBytes) throws IOException {
        if (response == null) throw new IOException("Phản hồi rỗng.");
        if (fileBytes != null && fileBytes.length > MAX_BINARY_BYTES) {
            throw new IOException("Kích thước tệp phản hồi vượt quá giới hạn 20 MB.");
        }
        writeRawFrame(out, response, fileBytes);
    }

    public static SocketResponse.Frame readResponse(DataInputStream in) throws IOException {
        RawFrame raw = readRawFrame(in, MAX_JSON_BYTES, MAX_BINARY_BYTES);
        SocketResponse response = JSON.readValue(raw.jsonBytes(), SocketResponse.class);
        if (response == null || response.requestId() == null || response.requestId().isBlank()) {
            throw new IOException("Phản hồi Socket thiếu requestId.");
        }
        return new SocketResponse.Frame(response, raw.binaryBytes());
    }

    public static void validateRequestEnvelope(SocketRequest request, byte[] fileBytes) throws IOException {
        if (request == null) throw new IOException("Yêu cầu Socket rỗng.");
        if (request.requestId() == null || request.requestId().isBlank()
                || request.requestId().length() > MAX_REQUEST_ID_LEN) {
            throw new IOException("requestId không hợp lệ (1.." + MAX_REQUEST_ID_LEN + " ký tự).");
        }
        if (request.action() == null || request.action().isBlank()
                || request.action().length() > MAX_ACTION_LEN) {
            throw new IOException("Tên lệnh action không hợp lệ.");
        }
        if (request.token() != null && request.token().length() > MAX_TOKEN_LEN) {
            throw new IOException("Token vượt quá độ dài cho phép.");
        }
        if (request.fileName() != null && request.fileName().length() > MAX_FILENAME_LEN) {
            throw new IOException("Tên tệp vượt quá giới hạn.");
        }
        if (request.params() != null) {
            if (request.params().size() > MAX_PARAMS) {
                throw new IOException("Số lượng tham số vượt quá giới hạn " + MAX_PARAMS + ".");
            }
            for (Map.Entry<String, String> entry : request.params().entrySet()) {
                if (entry.getKey() == null || entry.getKey().length() > MAX_PARAM_KEY_LEN) {
                    throw new IOException("Tên tham số không hợp lệ.");
                }
                if (entry.getValue() != null && entry.getValue().length() > MAX_PARAM_VALUE_LEN) {
                    throw new IOException("Giá trị tham số vượt quá giới hạn.");
                }
            }
        }
        if (fileBytes != null && fileBytes.length > MAX_BINARY_BYTES) {
            throw new IOException("Kích thước tệp tải lên vượt quá giới hạn 20 MB.");
        }
    }

    private record RawFrame(byte[] jsonBytes, byte[] binaryBytes) {}

    private static void writeRawFrame(DataOutputStream out, Object envelope, byte[] binary) throws IOException {
        byte[] jsonBytes = JSON.writeValueAsBytes(envelope);
        if (jsonBytes.length < 1 || jsonBytes.length > MAX_JSON_BYTES) {
            throw new IOException("Gói tin JSON vượt giới hạn cho phép (" + MAX_JSON_BYTES + " bytes).");
        }
        int binaryLength = binary == null ? 0 : binary.length;
        if (binaryLength < 0 || binaryLength > MAX_BINARY_BYTES) {
            throw new IOException("Gói tin nhị phân vượt giới hạn cho phép (" + MAX_BINARY_BYTES + " bytes).");
        }
        out.writeInt(MAGIC);
        out.writeInt(VERSION);
        out.writeInt(jsonBytes.length);
        out.write(jsonBytes);
        out.writeInt(binaryLength);
        if (binaryLength > 0) {
            out.write(binary);
        }
        out.flush();
    }

    private static RawFrame readRawFrame(DataInputStream in, int maxJson, int maxBinary) throws IOException {
        int magic = in.readInt();
        if (magic != MAGIC) {
            throw new IOException("Sai chữ ký giao thức TCP Socket (magic không hợp lệ).");
        }
        int version = in.readInt();
        if (version != VERSION) {
            throw new IOException("Phiên bản giao thức TCP Socket không được hỗ trợ: " + version);
        }
        int jsonLen = in.readInt();
        if (jsonLen < 1 || jsonLen > maxJson) {
            throw new IOException("Kích thước gói JSON không hợp lệ hoặc vượt giới hạn: " + jsonLen);
        }
        byte[] jsonBytes = new byte[jsonLen];
        in.readFully(jsonBytes);
        int binaryLen = in.readInt();
        if (binaryLen < 0 || binaryLen > maxBinary) {
            throw new IOException("Kích thước dữ liệu tệp không hợp lệ hoặc vượt giới hạn: " + binaryLen);
        }
        byte[] binaryBytes = binaryLen == 0 ? new byte[0] : new byte[binaryLen];
        if (binaryLen > 0) {
            in.readFully(binaryBytes);
        }
        return new RawFrame(jsonBytes, binaryBytes);
    }
}
