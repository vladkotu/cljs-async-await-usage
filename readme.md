## Auto execute as node script
```
clj -M -m cljs.main -t node -m playground.core
```

## build for testing in browser
```
clj -M -m cljs.main -t browser -c playground.core
```
than
```
python3  -m http.server 8182 --directory ./
```

## Start cljs browser based nrepl
```
clj -M -m nrepl.cmdline \
  --middleware '[cider.nrepl/cider-middleware,cider.piggieback/wrap-cljs-repl]'
```

later pick type of repl when connecting using cider

## Start cljs browser based prepl

```
clj \
  -J-Dclojure.server.browser='{:port 5555 :accept cljs.server.browser/prepl}' \
  -M -m cljs.main --repl-env browser  -r
```
