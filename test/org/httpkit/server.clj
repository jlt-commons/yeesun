(ns org.httpkit.server
  "The part of http-kit's server that antq.test-helper uses, for Jolt."
  (:require
   [ring-chez.adapter :as adapter]))

(defn run-server
  [handler {:keys [ip port]}]
  (adapter/run-server handler {:host ip :port port}))

(defn server-port
  [server]
  (:port server))

(defn server-stop!
  [server]
  (adapter/stop-server server))
