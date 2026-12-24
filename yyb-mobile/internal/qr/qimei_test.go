package qr

import (
	"strings"
	"testing"
)

func TestQimeiGuidSeedFixedVector(t *testing.T) {
	const want = uint64(0xac5a52eef97aa829)
	if got := QimeiGuidSeed("abc"); got != want {
		t.Fatalf("QimeiGuidSeed(abc) = %#x, want %#x", got, want)
	}
	// PC 先 ToLower 再拼前缀，大小写 GUID 得到同一个种子。
	if QimeiGuidSeed("ABC") != QimeiGuidSeed("abc") {
		t.Fatal("seed should ignore GUID case")
	}
}

func TestDerivedQimei36FixedVector(t *testing.T) {
	if got, want := DerivedQimei36([]byte("abc")), "1786bfc49ffcdde7f1fc280ecc939df39e56"; got != want {
		t.Fatalf("DerivedQimei36(abc) = %q, want %q", got, want)
	}
	if got, want := DeriveQimei36ForGUID("0123456789abcdef0123456789abcdef"), "e77e066009c1237032e68d511e47f53559df"; got != want {
		t.Fatalf("DeriveQimei36ForGUID = %q, want %q", got, want)
	}
}

func TestQimei36NormalizationAndPCFormat(t *testing.T) {
	const pc = "0123456789abcdef01234567" + "3000" + "89abcdef"
	if _, ok := NormalizeAppstoreQimei36(" " + strings.ToUpper(pc) + " "); !ok {
		t.Fatal("valid qimei36 rejected")
	}
	if !IsPCAppstoreQimei36(pc) {
		t.Fatal("PC qimei36 (chars 24..27 == 3000) rejected")
	}
	if !IsLegacySharedAppstoreQimei36(strings.ToUpper(LegacySharedAppstoreQimei36)) {
		t.Fatal("legacy shared qimei36 not detected case-insensitively")
	}
	if !IsPCAppstoreQimei36(LegacySharedAppstoreQimei36) {
		t.Fatal("legacy constant itself is PC-shaped; detection relies on IsLegacy")
	}
	if IsPCAppstoreQimei36("0123456789abcdef0123456789abcdef0123") {
		t.Fatal("non-PC qimei36 accepted")
	}
	if _, ok := NormalizeAppstoreQimei36("zz" + strings.Repeat("0", 34)); ok {
		t.Fatal("non-hex qimei36 accepted")
	}
	if _, ok := NormalizeAppstoreQimei36("abcd"); ok {
		t.Fatal("short qimei36 accepted")
	}
}

func TestNewAppstoreGUIDFormat(t *testing.T) {
	seen := map[string]bool{}
	for i := 0; i < 16; i++ {
		guid, err := NewAppstoreGUID()
		if err != nil {
			t.Fatal(err)
		}
		if len(guid) != 32 {
			t.Fatalf("guid length = %d, want 32 (%q)", len(guid), guid)
		}
		if guid[12] != '4' {
			t.Fatalf("guid version nibble = %c, want 4 (%q)", guid[12], guid)
		}
		if !strings.ContainsRune("89ab", rune(guid[16])) {
			t.Fatalf("guid variant nibble = %c, want 8/9/a/b (%q)", guid[16], guid)
		}
		if seen[guid] {
			t.Fatalf("duplicate guid generated: %s", guid)
		}
		seen[guid] = true
	}
}

func TestResolveDeviceKeepsExistingPair(t *testing.T) {
	const guid = "0123456789abcdef0123456789abcdef"
	const pcQimei = "0123456789abcdef01234567" + "3000" + "89abcdef"
	dev, err := ResolveDevice(strings.ToUpper(guid), strings.ToUpper(pcQimei))
	if err != nil {
		t.Fatal(err)
	}
	if dev.GUID != guid {
		t.Fatalf("GUID = %q, want normalized %q", dev.GUID, guid)
	}
	if dev.Qimei36 != pcQimei {
		t.Fatalf("Qimei36 = %q, want preserved %q", dev.Qimei36, pcQimei)
	}
}

func TestResolveDeviceReplacesLegacySharedQimei(t *testing.T) {
	const guid = "0123456789abcdef0123456789abcdef"
	dev, err := ResolveDevice(guid, LegacySharedAppstoreQimei36)
	if err != nil {
		t.Fatal(err)
	}
	if dev.GUID != guid {
		t.Fatalf("GUID changed: %q", dev.GUID)
	}
	if dev.Qimei36 == LegacySharedAppstoreQimei36 || dev.Qimei36 == "" {
		t.Fatalf("legacy shared qimei36 was reused: %q", dev.Qimei36)
	}
	if dev.Qimei36 != DeriveQimei36ForGUID(guid) {
		t.Fatalf("Qimei36 = %q, want derived %q", dev.Qimei36, DeriveQimei36ForGUID(guid))
	}
}

func TestResolveDeviceGeneratesAndIsStable(t *testing.T) {
	dev, err := ResolveDevice("", "")
	if err != nil {
		t.Fatal(err)
	}
	if len(dev.GUID) != 32 || len(dev.Qimei36) != 36 {
		t.Fatalf("unexpected identity: %+v", dev)
	}
	if dev.Qimei36 != DeriveQimei36ForGUID(dev.GUID) {
		t.Fatalf("Qimei36 = %q, want derived from generated GUID", dev.Qimei36)
	}
	// 再次用 "guid 为空但 qimei 非空" 解析时，不能把旧的 qimei 绑到新 GUID 上。
	other, err := ResolveDevice("", dev.Qimei36)
	if err != nil {
		t.Fatal(err)
	}
	if other.GUID == dev.GUID {
		t.Fatal("expected a fresh GUID when guid input is missing")
	}
	if other.Qimei36 == dev.Qimei36 {
		t.Fatal("stale qimei36 was attached to a different GUID")
	}
	// 合法 GUID + 上一步派生出来的 qimei36 再传回来，必须原样保持（稳定持久化）。
	round, err := ResolveDevice(other.GUID, other.Qimei36)
	if err != nil {
		t.Fatal(err)
	}
	if round != other {
		t.Fatalf("round-trip identity changed: got %+v, want %+v", round, other)
	}
}

func TestResolveDeviceEnvOverride(t *testing.T) {
	const guid = "0123456789abcdef0123456789abcdef"
	const envPC = "fedcba9876543210fedcba98" + "3000" + "01234567"
	t.Setenv(envAppstoreQimei36, envPC)
	dev, err := ResolveDevice(guid, LegacySharedAppstoreQimei36)
	if err != nil {
		t.Fatal(err)
	}
	if dev.Qimei36 != envPC {
		t.Fatalf("Qimei36 = %q, want env override %q", dev.Qimei36, envPC)
	}
	// 非 PC 型 / 旧默认值会被忽略，回退派生。
	t.Setenv(envAppstoreQimei36, LegacySharedAppstoreQimei36)
	dev, err = ResolveDevice(guid, "")
	if err != nil {
		t.Fatal(err)
	}
	if dev.Qimei36 == LegacySharedAppstoreQimei36 {
		t.Fatal("legacy env value was accepted")
	}
}
