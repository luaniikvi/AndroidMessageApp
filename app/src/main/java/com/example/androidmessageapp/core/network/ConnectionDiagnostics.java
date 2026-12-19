package com.example.androidmessageapp.core.network;

import java.io.EOFException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.function.Consumer;
import javax.net.ssl.SSLException;

/** Debug app installs the sink. Never print exception messages, URLs or server-provided text. */
public final class ConnectionDiagnostics {
    private static volatile Consumer<String> logger;
    private ConnectionDiagnostics() { }

    public static void setLogger(Consumer<String> sink) { logger = sink; }
    public static boolean enabled() { return logger != null; }

    public static void log(String event) {
        Consumer<String> sink = logger;
        if (sink != null) sink.accept(event);
    }

    public static String cause(Throwable error) {
        String fallback = "UNKNOWN";
        for (int i = 0; error != null && i < 10; i++, error = error.getCause()) {
            if (error instanceof UnknownHostException) return "DNS";
            if (error instanceof SocketTimeoutException || error instanceof java.util.concurrent.TimeoutException
                    || "timeout".equalsIgnoreCase(error.getMessage())) return "TIMEOUT";
            if (error instanceof java.security.cert.CertificateExpiredException) return "TLS_CERT_EXPIRED";
            if (error instanceof java.security.cert.CertificateNotYetValidException) return "TLS_CERT_NOT_YET_VALID";
            if (error instanceof java.security.cert.CertPathValidatorException) {
                java.security.cert.CertPathValidatorException.Reason reason =
                        ((java.security.cert.CertPathValidatorException) error).getReason();
                if (reason == java.security.cert.PKIXReason.NO_TRUST_ANCHOR) return "TLS_NO_TRUST_ANCHOR";
                fallback = "TLS_CERT_PATH";
            } else if (error instanceof java.security.cert.CertificateException) fallback = "TLS_CERTIFICATE";
            else if (error instanceof javax.net.ssl.SSLPeerUnverifiedException) return "TLS_PEER_UNVERIFIED";
            else if (error instanceof javax.net.ssl.SSLProtocolException) fallback = "TLS_PROTOCOL";
            else if (error instanceof javax.net.ssl.SSLHandshakeException) fallback = "TLS_HANDSHAKE";
            else if (error instanceof SSLException && !fallback.startsWith("TLS")) fallback = "TLS";
            if (error instanceof NoRouteToHostException) return "NO_ROUTE";
            if (error instanceof ConnectException) return "CONNECT_FAILED";
            if (error instanceof EOFException) return "EOF";
            if (error instanceof SocketException && !fallback.startsWith("TLS")) fallback = "SOCKET_ERROR";
            else if (error instanceof java.io.IOException && "UNKNOWN".equals(fallback)) fallback = "IO_ERROR";
        }
        return fallback;
    }

    public static String serverCode(String code) {
        if (code == null) return "UNKNOWN";
        switch (code) {
            case "AUTH_REQUIRED": case "TOKEN_EXPIRED": case "SESSION_REVOKED":
            case "ACCESS_DENIED": case "RATE_LIMITED": case "INVALID_REQUEST":
            case "INVALID_RESPONSE": case "INTERNAL_ERROR": case "SERVICE_UNAVAILABLE":
                return code;
            default: return "OTHER";
        }
    }
}
