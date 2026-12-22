# fish-bot
## Signing

The signing key is never in this repository and never in its history. A deliverable build reads it
from the machine:

```
FISHBOT_KEYSTORE=/path/to/fishbot-release.jks \
FISHBOT_STORE_PASSWORD=... FISHBOT_KEY_ALIAS=fishbot FISHBOT_KEY_PASSWORD=... \
gradle assembleDebug
```

A build with `-PrequireSignature` fails unless a key is present, and any build fails outright if a
keystore file is found in the tree. CI compiles and tests only, so no key has to exist there.
