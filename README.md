# DnsShield

Android app: fast DNS picker, ad blocker and WireGuard client (Kotlin, Jetpack Compose).

- **DNS + Ad block**: local VpnService that captures only DNS, blocks ad/tracker domains, forwards the rest to the DNS you pick (UDP or encrypted DoH), with caching.
- **Fastest DNS**: benchmarks 9 public resolvers from your own connection and selects the fastest.
- **WireGuard VPN**: import `.conf` files or paste them; each config is one location. Needs your own servers or a provider's configs.

Build: open in Android Studio, or push to GitHub and download the APK from the Actions run.
