package mobile

import "testing"

func TestClientRejectsUnknownSession(t *testing.T) {
	client, err := NewClient()
	if err != nil {
		t.Fatal(err)
	}
	defer client.Close()
	if _, err = client.Poll("missing"); err == nil {
		t.Fatal("expected an unknown-session error")
	}
	if _, err = client.ConfirmAndGetCode("missing", "wx4e8cbe4fb0eca54c"); err == nil {
		t.Fatal("expected an unknown-session error")
	}
}

func TestClientWithDeviceReusesPersistedIdentity(t *testing.T) {
	first, err := NewClientWithDevice("", "")
	if err != nil {
		t.Fatal(err)
	}
	guid, qimei := first.DeviceGUID(), first.DeviceQimei36()
	_ = first.Close()
	if len(guid) != 32 || len(qimei) != 36 {
		t.Fatalf("unexpected generated identity: guid=%q qimei=%q", guid, qimei)
	}
	second, err := NewClientWithDevice(guid, qimei)
	if err != nil {
		t.Fatal(err)
	}
	defer second.Close()
	if second.DeviceGUID() != guid || second.DeviceQimei36() != qimei {
		t.Fatalf("persisted identity changed: got %q/%q, want %q/%q",
			second.DeviceGUID(), second.DeviceQimei36(), guid, qimei)
	}
}

func TestClientCancelAndCloseAreIdempotent(t *testing.T) {
	client, err := NewClient()
	if err != nil {
		t.Fatal(err)
	}
	client.Cancel("missing")
	client.Cancel("missing")
	if err = client.Close(); err != nil {
		t.Fatal(err)
	}
	if err = client.Close(); err != nil {
		t.Fatal(err)
	}
	if _, err = client.CreateQR(); err == nil {
		t.Fatal("closed client accepted a new QR session")
	}
}
