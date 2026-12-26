(ns ^:no-doc antq.record)

(def ?repository
  [:map [:url 'string?]])

(def ?type
  [:enum :git-sha :git-tag-and-sha :github-tag :java])

(def ?project
  [:enum :clojure :github-action])

(def ?dependency
  [:map
   ;; Required
   [:type ?type]
   [:file 'string?]
   [:name 'string?]
   [:version 'string?]
   [:project ?project]
   ;; Filled by version checking
   [:latest-version [:maybe 'string?]]
   [:repositories [:maybe [:map-of 'string? ?repository]]]
   [:changes-url [:maybe 'string?]]
   [:latest-name [:maybe 'string?]]
   [:only-newest-version? [:maybe 'boolean?]]
   [:exclude-versions [:maybe [:sequential 'string?]]]
   [:parent [:maybe 'string?]]])

(def ?dependencies
  [:sequential ?dependency])

;; The json and edn reporters print these keys, so removing one changes the output that
;; other programs read.
(defrecord Dependency
  [;; Dependency type keyword
   ;; e.g. :java, :git-sha or :github-tag
   type
   ;; File path for project configuration file
   file
   ;; Dependency name
   ;; e.g. "org.clojure/clojure", "medley/medley"
   name
   ;; Current version string
   version
   ;; Latest version string (Nullable)
   latest-version
   ;; Additional Maven repositories (Nullable)
   ;; e.g. {"nexus-snapshots" {:url "http://localhost:8081/repository/maven-snapshots/"}}
   repositories
   ;; Project type keyword
   ;; :clojure (deps.edn and bb.edn) or :github-action
   project
   ;; Changes URL for Version Control System (Nullable)
   changes-url
   ;; Latest dependency name (Nullable)
   ;; c.f. https://github.com/clojars/clojars-web/wiki/Verified-Group-Names
   latest-name
   ;; Keep only the newest version in the same file.
   only-newest-version?
   ;; Ignore versions that match the specified version range
   exclude-versions
   ;; Always nil. antq fills it for transitive dependencies, which yeesun doesn't check
   parent])
