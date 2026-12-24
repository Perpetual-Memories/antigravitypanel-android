package qr

import (
	"crypto/rand"
	"crypto/sha1"
	"crypto/sha256"
	"encoding/binary"
	"encoding/hex"
	"os"
	"strings"
)

// PC 2.0.3 的 appstore 设备身份常量（取自 wxcode-project.exe 反汇编，见
// 微信扫码登录改进_2.0.3.md §2、§4.3）。旧版应用宝 PC 客户端把同一个
// qimei36 发给所有机器，已被风控拉黑；2.0.3 改成每设备独立生成并持久化。
const (
	QimeiProfilePrefix = "yyb:qimei-profile:"
	QimeiDevicePrefix  = "yyb:appstore-device:"

	// IsLegacySharedAppstoreQimei36 比较的全局旧默认值。
	LegacySharedAppstoreQimei36 = "40c13e04ccc4ffd286e095a9300015718618"

	envAppstoreQimei36 = "YYB_APPSTORE_QIMEI36"
)

// DeviceIdentity 是 appstore 通道扫码会话使用的设备标识。
// GUID 是 32 位小写十六进制（无连字符 UUIDv4），Qimei36 是 36 位小写十六进制。
type DeviceIdentity struct {
	GUID    string
	Qimei36 string
}

// QimeiGuidSeed 还原 PC 的 qimeiGuidSeed：
// LittleEndian.Uint64(SHA256("yyb:qimei-profile:" + lower(guid))[:8])。
func QimeiGuidSeed(guid string) uint64 {
	sum := sha256.Sum256([]byte(QimeiProfilePrefix + strings.ToLower(guid)))
	return binary.LittleEndian.Uint64(sum[:8])
}

// DerivedQimei36 还原 PC 的本地兜底派生公式：
// hex(SHA1("yyb:appstore-device:" + in))[:36]。
func DerivedQimei36(in []byte) string {
	h := sha1.Sum(append([]byte(QimeiDevicePrefix), in...))
	return hex.EncodeToString(h[:])[:36]
}

// DeriveQimei36ForGUID 用 GUID 的字节派生一个稳定的 qimei36。
func DeriveQimei36ForGUID(guid string) string {
	return DerivedQimei36([]byte(strings.ToLower(strings.TrimSpace(guid))))
}

// NormalizeAppstoreQimei36 对齐 PC：trim + lower，必须是 36 位合法十六进制。
func NormalizeAppstoreQimei36(raw string) (string, bool) {
	s := strings.ToLower(strings.TrimSpace(raw))
	if len(s) != 36 {
		return "", false
	}
	if _, err := hex.DecodeString(s); err != nil {
		return "", false
	}
	return s, true
}

// IsLegacySharedAppstoreQimei36 判断是否为已被拉黑的旧全局共享默认值。
func IsLegacySharedAppstoreQimei36(raw string) bool {
	return strings.EqualFold(strings.TrimSpace(raw), LegacySharedAppstoreQimei36)
}

// IsPCAppstoreQimei36 对齐 PC：规范化后第 24..27 个字符必须是 "3000"。
func IsPCAppstoreQimei36(raw string) bool {
	s, ok := NormalizeAppstoreQimei36(raw)
	if !ok {
		return false
	}
	return s[24:28] == "3000"
}

func normalizeAppstoreGUID(raw string) (string, bool) {
	s := strings.ToLower(strings.TrimSpace(raw))
	if len(s) != 32 {
		return "", false
	}
	if _, err := hex.DecodeString(s); err != nil {
		return "", false
	}
	return s, true
}

// NewAppstoreGUID 还原 PC 的 newAppstoreGUID：16 字节随机数，按 UUIDv4
// 设置版本/变体位后输出 32 位小写十六进制（不带连字符）。
func NewAppstoreGUID() (string, error) {
	var b [16]byte
	if _, err := rand.Read(b[:]); err != nil {
		return "", err
	}
	b[6] = (b[6] & 0x0f) | 0x40
	b[8] = (b[8] & 0x3f) | 0x80
	return hex.EncodeToString(b[:]), nil
}

func appstoreQimeiFromEnv() string {
	raw := strings.TrimSpace(os.Getenv(envAppstoreQimei36))
	if raw == "" {
		return ""
	}
	s, ok := NormalizeAppstoreQimei36(raw)
	if !ok || IsLegacySharedAppstoreQimei36(s) || !IsPCAppstoreQimei36(s) {
		return ""
	}
	return s
}

// ResolveDevice 解析/补齐设备身份。规则：
//   - GUID 合法（32 位 hex）则沿用，否则生成新的 UUIDv4 风格 GUID；
//   - 只有「GUID 合法且已绑定的 qimei36 合法、非旧共享默认值」时才沿用旧 qimei36；
//   - 否则用 PC 的 derivedQimei36 公式从 GUID 派生；
//   - YYB_APPSTORE_QIMEI36 环境变量（仅 PC 型且非旧默认值时）优先，方便测试覆盖。
//
// 注意：PC 的 IsPCAppstoreQimei36 还会检查第 24..27 位是否为 "3000"；本地派生值
// 通常不满足，但 PC 自己也会在强制新建设备时直接使用 derivedQimei36 的结果。
// 一旦生成就由调用方持久化并原样复用，避免每次启动都变成"新设备"。
func ResolveDevice(guid, qimei36 string) (DeviceIdentity, error) {
	guidNorm, guidOK := normalizeAppstoreGUID(guid)
	// 传入 GUID 为空/非法时，旧 qimei36 不再可信（它属于另一台设备）。
	legacyPair := guidOK
	if !guidOK {
		generated, err := NewAppstoreGUID()
		if err != nil {
			return DeviceIdentity{}, err
		}
		guidNorm = generated
	}
	if env := appstoreQimeiFromEnv(); env != "" {
		return DeviceIdentity{GUID: guidNorm, Qimei36: env}, nil
	}
	if legacyPair {
		if q, ok := NormalizeAppstoreQimei36(qimei36); ok && !IsLegacySharedAppstoreQimei36(q) {
			return DeviceIdentity{GUID: guidNorm, Qimei36: q}, nil
		}
	}
	return DeviceIdentity{
		GUID:    guidNorm,
		Qimei36: DeriveQimei36ForGUID(guidNorm),
	}, nil
}

// normalizeStoredDevice 校验已经持久化的一对设备标识；任一非法都视为缺失。
func normalizeStoredDevice(guid, qimei36 string) (DeviceIdentity, bool) {
	g, okG := normalizeAppstoreGUID(guid)
	q, okQ := NormalizeAppstoreQimei36(qimei36)
	if !okG || !okQ || IsLegacySharedAppstoreQimei36(q) {
		return DeviceIdentity{}, false
	}
	return DeviceIdentity{GUID: g, Qimei36: q}, true
}
