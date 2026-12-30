#pragma once

// Public half of the firmware signing key (tools/keygen.sh). Safe to publish.
namespace openski::update {
inline constexpr char kPublicKeyPem[] = R"PEM(-----BEGIN PUBLIC KEY-----
MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE0faWu/Wbk9Jrll4S3LjW+v/kC0gX
I6l1hk/GTNSGO2PpNFtwe6toDxpz3neGTxgoCPFQ+oAQTdM/QCsjmQGBHw==
-----END PUBLIC KEY-----
)PEM";
}  // namespace openski::update
