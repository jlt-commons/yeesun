(ns ^:no-doc antq.impl.antq-meta
  "Metadata about antq itself"
  (:require
   [antq.impl.resolver :as resolver]
   [clojure.java.io :as io]
   [clojure.string :as str]))

(def antq-version
  (-> (io/resource "com.github.liquidz/antq/VERSION")
      slurp
      str/trim))

(def user-agent
  "As per convention discussed for clojars"
  (str "antq/" antq-version " " resolver/description))

(comment
  antq-version
  ;; => "2.12.119-SNAPSHOT"

  user-agent
  ;; => "antq/2.12.119-SNAPSHOT tools.deps/0.31.1646"

  :eoc)
