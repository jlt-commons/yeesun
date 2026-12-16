(ns antq.test-report
  (:require
   [clojure.test]))

(def platform
  (cond
    (System/getProperty "babashka.version") (str "bb " (System/getProperty "babashka.version"))
    (System/getProperty "jolt.version") (str "jolt " (System/getProperty "jolt.version"))
    :else (str "jdk " (System/getProperty "java.version") " clj " (clojure-version))))

(defmethod clojure.test/report :begin-test-var [m]
  (let [test-name (-> m :var meta :name)]
    (println (format "=== %s [%s]" test-name platform))))
