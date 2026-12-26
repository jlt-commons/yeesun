(ns ^:no-doc antq.impl.antq-meta
  "Metadata about yeesun itself"
  (:require
   [antq.impl.resolver :as resolver]
   [clojure.java.io :as io]
   [clojure.string :as str]))

(def version
  (-> (io/resource "yeesun/VERSION")
      slurp
      str/trim))

(def user-agent
  "As per convention discussed for clojars, e.g. `yeesun/0.1.0 jolt/0.8.37`"
  (str "yeesun/" version " " resolver/description))
