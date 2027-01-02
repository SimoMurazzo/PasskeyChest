/*
 * Runs inside Google Play Services, in its WebAssembly sandbox, when an app asks to import
 * passkeys: offers PasskeyChest as an app to import from. It sees the request and what PasskeyChest
 * registered (see ExportOffer.kt), which is the app's name and icon and nothing about any passkey.
 *
 * build.sh compiles it to app/src/main/res/raw/transfer_matcher.wasm.
 */
#define HOST(f) __attribute__((import_module("credman"), import_name(#f))) f

void HOST(GetRequestSize)(unsigned *size);
void HOST(GetRequestBuffer)(void *buffer);
void HOST(GetCredentialsSize)(unsigned *size);
unsigned HOST(ReadCredentialsBuffer)(void *buffer, unsigned offset, unsigned length);
void HOST(AddExportEntry)(const char *id, const char *icon, unsigned icon_size, const char *title, const char *subtitle, const char *warning);

static char request[65536], data[65536];

static const char *after(const char *s) { while (*s) s++; return s + 1; }

void _start(void) {
    static const char wanted[] = "\"passkey\"";
    unsigned request_size = 0, size = 0;
    GetRequestSize(&request_size);
    GetCredentialsSize(&size);
    /* Nothing registered: exporting is turned off. */
    if (size == 0 || size >= sizeof data || request_size > sizeof request) return;
    GetRequestBuffer(request);
    ReadCredentialsBuffer(data, 0, size);
    for (unsigned i = 0; i + sizeof wanted - 1 <= request_size; i++) {
        unsigned k = 0;
        while (k < sizeof wanted - 1 && request[i + k] == wanted[k]) k++;
        if (k < sizeof wanted - 1) continue;
        /* What was registered: id and title, each ending in a zero byte, then the icon. */
        const char *title = after(data), *icon = after(title);
        AddExportEntry(data, icon, data + size - icon, title, "", 0);
        return;
    }
}
