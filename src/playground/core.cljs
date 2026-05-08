(ns playground.core
  (:require
   [cljs.core :as cc :refer [await] :rename {await aw}]))

(enable-console-print!)

(defn ^:async foo-42 []
  (js/Promise.resolve :foo-42))

(type (foo-42)) ;; => #object[Promise]

((^:async fn []
   (println (await (foo-42))) ;; :foo-42
   ))

(defn ^:async foo [n]
  (if (odd? n)
    (js/Promise.reject n)
    (js/Promise.resolve n)))

((^:async fn []
   (try (await (foo 1))
        (catch :default e ;; js/Error will not capture
          (println e)))))

;; arity error
((^:async fn []
   (try (await (foo 1 2 3))
        (catch :default e ;; js/Error will not capture
          (println {:error e})))))
;; WARNING: Wrong number of args (3) passed to playground.core/foo at
;; AND println {:error 1}.... 

;; Calling non async inside await
(defn just-foo [] 42)
((^:async fn []
   (try (println {:result (await (just-foo))}) ;; => {:result 42}
        (catch :default e
          (println {:just-error e})))))

;; TypeError
(defn ftype-error []
  (let [x 32] (x)))

((^:async fn [] (try (await (ftype-error))
                     (catch :default e
                       (println {:type-error e})))))
;; Prints {:type-error #object[TypeError TypeError: x.call is not a function]}
;; in nodejs repl
;; Stack in infinite loop in browser repl
;; It actually captured inside browser when no repl involved

(defn delay-resolve [val delay]
  (new js/Promise (fn [resolve]
                    (js/setTimeout #(do
                                      ;; (println {:status "resolved"})
                                      (resolve val))
                                   delay))))

(defn delay-reject [val delay]
  (new js/Promise (fn [_resolve reject]
                    (js/setTimeout #(reject val)
                                   delay))))

(defn foo1 []
  ;; (println "foo1 started")
  (delay-resolve :multi-foo1 (rand-int 20)))

(defn foo2 []
  ;; (println "foo2 started")
  (delay-resolve :multi-foo2 (rand-int 20)))

(defn foo3 []
  ;; (println "foo3 started")
  (delay-reject :multi-foo3 (rand-int 20)))

;; rejected promise if foo3 breaks flow (foo2 never executed)
((^:async fn []
   (try (let [v1 (await (foo1))
              v3 (await (foo3))
              v2 (await (foo2))]
          (println {:v1 v1 :v2 v2 :v3 v3}))
        (catch :default e
          (println {:interrupted e})))))
;; foo1 started
;; foo3 started
;; {:interrupted :multi-foo3}

;; Vector of promises + threading await
((^:async fn []
   (try (println {:3friends (->> [(foo1) (foo2)]
                                 (js/Promise.all)
                                 (await)
                                 (js->clj))})
        (catch :default e
          (println {:interrupted e})))))
;; foo1 started
;; foo2 started
;; {:3friends [:multi-foo1 :multi-foo2]}

((^:async fn []
   (try (println {:3friends (->> [(foo1) (foo3) (foo2)]
                                 (js/Promise.all)
                                 (await)
                                 (js->clj))})
        (catch :default e
          (println {:interrupted e})))))

;; Any
(defn ^:async multi-promise [promises resolver]
  (try
    (let [result (js->clj (await (case resolver
                                   :any (js/Promise.any promises)
                                   :all (js/Promise.all promises)
                                   :race (js/Promise.race promises)
                                   :all-settled (js/Promise.allSettled promises)))
                          :keywordize-keys true)]
      (println result)
      result)
    (catch :default e
      (println {:interrupted e}))))

(multi-promise [(foo1) (foo2) (foo3)] :all) ;; {:interrupted :multi-foo3}
(multi-promise [(foo1) (foo2) (foo3)] :any);; {:result (either foo1 of foo2)}
;; grap only succedded
((^:async fn [] (->> :all-settled
                     (multi-promise [(foo1) (foo2) (foo3)])
                     (aw)
                     (into [] (comp
                               (filter (comp #{"fulfilled"} :status))
                               (map :value)))
                     (println))))

(multi-promise [(foo1) (foo1) (foo2)] :all) ;; [:multi-foo1 :multi-foo1 :multi-foo2]
(multi-promise [(foo1) (foo2) (foo3)] :race) ;; either :multi-foo2 or :multi-foo1 
(multi-promise [(foo3) (foo3) (foo3) (foo3) (foo1)] :race)  ;; either interrupted or foo1 (depends who finished first)

;; Does async auto-wrap non-promise return values?
(defn ^:async returns-plain [] 42)
((^:async fn [] (println (type (returns-plain)))))  ;; Promise 

((^:async fn []
   (try (await (foo 1)) ;; this rejects
        (catch :default e (println {:error e}))
        (finally (println "cleanup runs regardless"))))) ;; it runs

((^:async fn []
   (try (await (foo 2)) ;; thise resolves
        (catch :default e (println {:error e}))
        (finally (println "cleanup runs regardless")))))

;; await inside loop recur 
((^:async fn []
   (loop [i 0]
     (when (< i 5)
       (println (await (delay-resolve i (rand-int 50))));; 0 1 2 3 4
       (recur (inc i))))))

;; Does this actually await each one or return a seq of promises?
((^:async fn []
  (let [results (->> [1 2 3]
                     (map (^:async fn [i] (await (delay-resolve i 10))))
                     js/Promise.all
                     await)]
     (println results))))
;; need to await second time out of mapping op

;; vs doseq
((^:async fn []
   (doseq [i [1 2 3]]
     (println (await (delay-resolve i (/ 1000 i))))))) ;; this println 1 2 3

;; Consuming async fn without await
(-> (foo-42)
    (.then #(println {:then-result %})) ;; then captures
    (.catch #(println {:then-error %})))

(defn ^:async inner [] (await (delay-resolve :inner 10)))
(defn ^:async outer [] (let [x (await (inner))] [x :outer]))
((^:async fn [] (println (await (outer)))));; [:inner :outer]


(defn ^:async with-timeout [promise ms]
  (await (js/Promise.race
          [promise
           (delay-reject :timeout ms)])))

((^:async fn []
   (try (println (await (with-timeout (delay-resolve :ok 50) 10))) ;; :timeout
        (catch :default e (println {:timed-out e})))))


;; multiple catch clauses
((^:async fn []
   (try (await (delay-reject (js/TypeError. "boom") 10))
        (catch js/TypeError e (println {:type-error (.-message e)})) ;; capture
        (catch :default e (println {:other e})))))


(defn ^:async impl []
  (let [a (await (delay-resolve 42 10))
        b (await (delay-resolve 42 10))]
    (+ a b)))
(defmulti fetcher identity)
(defmethod ^:async fetcher :api [_]
  (impl))
;; no  ^:async dont't work here?

(-> (fetcher :api) (.then println)) ;; 84


;; throw inside async - does it become a rejection?
(defn ^:async throws [] (throw (js/Error. "boom")))
((^:async fn []
   (try (await (throws))
        (catch js/TypeError e (println {:type-error (.-message e)}))
        (catch :default e (println {:other e})))))
