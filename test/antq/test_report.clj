(ns antq.test-report
  (:require
   [clojure.test]))

(defmethod clojure.test/report :begin-test-var [m]
  (println (format "=== %s" (-> m :var meta :name))))
