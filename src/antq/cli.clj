(ns ^:no-doc antq.cli
  (:require
   [antq.impl.antq-meta :as antq-meta]
   [antq.util.file :as u.file]
   [antq.util.os :as os]
   [antq.util.report :as u.report]
   [babashka.cli :as cli]
   [babashka.fs :as fs]
   [clojure.set :as cset]
   [clojure.string :as str]))

(def ^:private valid-reporter
  ["table"
   "format"
   "json"
   "edn"])

(def ^:private valid-project-type
  ["babashka"
   "clojure-cli"
   "github-action"])

(defn- multi-value
  ([coll arg-value]
   (multi-value coll arg-value :default))
  ([coll arg-value sep-type]
   (into (or coll [])
         (str/split (str arg-value)
                    (if (and (os/windows?) (= :path sep-type))
                      #";"
                      #":")))))

(def ^:private path-multi-value #(multi-value %1 %2 :path))

(defn- multi-value-tip
  ([option sample-values]
   (multi-value-tip option sample-values :default))
  ([option sample-values sep-type]
   (let [[sep-char sep-char-name] (if (and (os/windows?) (= :path sep-type))
                                    [";" "semicolon"]
                                    [":" "colon"])
         extra-tip (when (= :path sep-type)
                     "\n(Separator char for this option is OS-specific : on macOS/Linux ; on Windows)")]
     (str (format "for multiple, repeat arg, ex: %s\n or use %s separators: %s=%s"
                  (str/join " " (mapv #(str option "=" %) sample-values))
                  sep-char-name
                  option
                  (str/join sep-char sample-values))
          extra-tip))))

(def ^:private path-multi-value-tip #(multi-value-tip %1 %2 :path))

(defn- compound-value-coercer
  [first-key second-key]
  (fn [s]
    (zipmap [first-key second-key]
            (str/split s #"=" 2))))

(defn- compound-value-validator
  [checks]
  {:pred (fn [value]
           (every? #(not (% value)) checks))
   :ex-msg (fn [{:keys [flag value]}]
             (when-let [fail-msg (some #(% value) checks)]
               (format "Invalid value for %s %s" flag fail-msg)))})

(defn- enum-check
  [field-name valid-vals value]
  (when-not ((set valid-vals) value)
    (str field-name ": " value ". Expected one of: " (str/join ", " valid-vals))))

(defn- field-must-be-specified-check
  [field-name value]
  (when (str/blank? value)
    (str field-name ": must be specified")))

(defn- file-exists-check
  [field-name value]
  (when (not (fs/exists? (u.file/tilde->home value)))
    (str field-name ": file not found: " value)))

(defn- is-file-check
  [field-name value]
  (when (not (fs/regular-file? (u.file/tilde->home value)))
    (str field-name ": must be a file: " value)))

(def ^:private cli-options
  {:exclude
   {:ref "<artifact-name[@version]>"
    :collect multi-value
    :desc "Skip version checking for specified artifacts or versions"
    :extra-desc (multi-value-tip "--exclude" ["art1" "art2@1.23"])}

   :focus
   {:ref "<artifact-name[@version]>"
    :collect multi-value
    :desc "Only version check for specified artifacts"
    :extra-desc (multi-value-tip "--focus" ["art1" "art2"])}

   :skip
   {:ref "<project-type>"
    :collect multi-value
    :enum valid-project-type
    :desc (str "One of: " (str/join "|" valid-project-type))
    :extra-desc (multi-value-tip "--skip" ["babashka" "github-action"])}

   :error-format
   {:ref "<error-format>"
    :coerce :string
    :desc "Customize output for outdated dependencies"}

   :reporter
   {:ref "<output-format>"
    :coerce :string
    :default "table"
    :enum valid-reporter
    :desc (str "One of: " (str/join "|" valid-reporter))}

   :directory
   {:alias :d
    :ref "<directory>"
    :collect path-multi-value
    :default []
    :default-desc "./"
    :validate {:pred #(let [d (u.file/tilde->home %)]
                        (and (fs/exists? d) (fs/directory? d)))
               :ex-msg (fn [{:keys [value flag]}]
                         ;; match verbiage of default bb cli
                         (format "Invalid value for option %s: %s. Must be a directory."
                                 flag value))}
    :desc "Add to search path for projects\nAutomatically includes ./ unless --exclude-cwd specified"
    :extra-desc (path-multi-value-tip "--directory" ["dira" "dirb"])}

   :exclude-cwd
   {:coerce boolean
    :desc "Don't automatically include ./ in project search path"}

   :file
   {:coerce [(compound-value-coercer :project-type :file)]
    :ref "<project-type>=<file>"
    :desc (str "Analyze a specific <file> of <project-type>\n"
               "<project-type> one of: " (str/join "|" valid-project-type))
    :extra-desc "for multiple, repeat arg, ex: --file=clojure-cli=foo.edn --file=babashka=bar.edn"
    :validate (compound-value-validator
               [#(enum-check "<project-type>" valid-project-type (:project-type %))
                #(field-must-be-specified-check "<file>" (:file %))
                #(file-exists-check "<file>" (:file %))
                #(is-file-check "<file>" (:file %))])}

   :upgrade
   {:coerce boolean
    :desc "Upgrade outdated versions interactively"}

   :verbose
   {:coerce boolean
    :desc "Do some extra logging"}

   :force
   {:coerce boolean
    :desc "Use with upgrade for non-interactive upgrade"}

   :jolt
   {:coerce boolean
    :desc "Jolt projects: with --upgrade, change only jolt-lang/jolt pins and tagged git deps; report the rest"}

   :tag-bare-shas
   {:coerce boolean
    :desc "Add the matching :git/tag to git deps pinned by sha alone; with --upgrade, write it"}

   :ignore-locals
   {:coerce boolean
    :desc "Ignore versions installed in your local maven repository"}

   :no-diff
   {:coerce :boolean
    :deprecated "Please use --no-changes instead."}

   :no-changes
   {:coerce boolean
    :desc "Skip reporting changes between outdated deps and current versions"}

   :changes-in-table
   {:coerce boolean
    :desc "Show changes URLs in table when using table reporter"}

   :no-progress
   {:coerce boolean
    :desc "Skip progress reporting"}

   :no-color
   {:coerce boolean
    :desc "Don't use ANSI colored text"}

   :cooldown
   {:ref "<duration>"
    :coerce :string
    :validate {:pred u.report/cooldown-days
               :ex-msg (fn [{:keys [flag value]}]
                         (u.report/invalid-cooldown-message flag value))}
    :desc (str "Add cooldown reporting, suggest/upgrade releases at least <duration> old, e.g. 7d.\n"
               " applies to Maven dependencies only.")}

   :version
   {:coerce :boolean
    :desc "Show version"}

   :help
   {:alias :h
    :coerce :boolean
    :desc "Show usage help"}})

(defn- kw->str
  [kw]
  (subs (str kw) 1))

(defn- styled-long-opt
  [longopt]
  (str "--" (kw->str longopt)))

(defn- styled-alias
  [alias]
  (str "-" (kw->str alias)))

(defn- fmt-option-ref
  [long-opt ref]
  (str (styled-long-opt long-opt) (if ref "=" " ") ref))

(defn- opts->table
  "Based on bb cli opts->table but uses less screen width."
  [{:keys [spec order]}]
  (mapv (fn [[long-opt {:keys [alias default default-desc ref desc extra-desc]}]]
          (let [option (cond->> (fmt-option-ref long-opt ref)
                         alias (str (styled-alias alias) ","))
                desc (->> [(if-let [default (or default-desc
                                                (when (some? default) (str default)))]
                             (format "%s\n default: %s" desc default)
                             desc)
                           (when extra-desc
                             (str " " extra-desc))]
                          (keep identity)
                          (str/join "\n"))]

            [option desc]))
        (let [order (or order (keys spec))]
          (map (fn [k] [k (spec k)]) order))))

(defn- format-opts
  "customized bb cli format-opts"
  [{:as cfg}]
  (cli/format-table {:rows (opts->table cfg) :indent 1 :wrap false}))

(defn- deprecation-warnings
  [opts]
  (into [] (keep
            (fn [deprecated-opt]
              (when (deprecated-opt opts)
                {:type :antq/cli
                 :cause :deprecation
                 :msg (format "%s is deprecated and will be deleted in a future release. %s"
                              (styled-long-opt deprecated-opt)
                              (-> cli-options deprecated-opt :deprecated))}))
            [:no-diff])))

(defn- post-validation-errors
  [{:keys [file]}]
  (loop [user-files file
         unique-files {}]
    (when-let [uf (first user-files)]
      (let [unique (-> uf :file u.file/tilde->home fs/real-path)]
        (if-let [dupe (get unique-files unique)]
          [{:msg (format "%s values must be unique, dupe found: %s"
                         (styled-long-opt :file)
                         (str/join " & " (distinct [(format "%s=%s" (:project-type dupe) (:file dupe))
                                                    (format "%s=%s" (:project-type uf) (:file uf))])))}]
          (recur (rest user-files)
                 (assoc unique-files unique uf)))))))

(defn- short-version
  []
  (str "yeesun " antq-meta/version))

(defn- long-version
  []
  (str (short-version) " on jolt " (System/getProperty "jolt.version")))

(defn usage-help
  "Return usage help as a string"
  []
  (str (short-version) "\n\n"
       "USAGE: [options..]\n"
       "\n"
       (format-opts {:spec cli-options
                     ;; match order from README, exclude deprecated and undocumented options
                     :order [:upgrade :force :jolt :tag-bare-shas :exclude
                             :directory :exclude-cwd :file
                             :focus :skip
                             :error-format :reporter :no-progress :no-color :ignore-locals
                             :no-changes :changes-in-table
                             :cooldown :verbose :version :help]})))

(def ^:private help-on-help
  "How to get help"
  "For full usage help, specify: --help")

(defn parse-args
  "Parses command line `args` and returns a map of:
  - `:warnings` - non-fatal issues, caller should display
  - `:errors` - fatal issues, caller should display
  - `:info` - text, caller should display (usage help or version)
  - `:opts` - parsed opts

  It is assumed caller will exit process on existence of:
  - `:errors` - non-zero exit
  - `:info` only - zero exit"
  [args]
  (let [errors (atom [])
        orig-args args
        {:keys [opts]} (cli/parse-args args {:spec (select-keys cli-options [:help :version])})]
    (cond
      (:help opts)
      {:info (usage-help)}

      (:version opts)
      {:info (long-version)}

      :else
      (let [{:keys [opts]} (cli/parse-args orig-args
                                           {:spec cli-options
                                            :error-fn (fn [error]
                                                        (swap! errors conj error))
                                            :restrict true
                                            :restrict-args true})
            errors (or (seq @errors)
                       (apply conj @errors (post-validation-errors opts)))
            ;; sometimes short plurals are more natural, let's go with that internally
            opts (cset/rename-keys opts {:file :files :directory :dirs})
            opts (cond-> opts
                   ;; escape special chars for error format
                   (:error-format opts)
                   (update :error-format (fn [f]
                                           (-> f
                                               (str/replace #"\\n" "\n")
                                               (str/replace #"\\t" "\t"))))
                   ;; optional adjust auto-include of cwd in :dirs project file search path
                   :always
                   (update :dirs (fn [d]
                                   (if (not (:exclude-cwd opts))
                                     (into ["."] d)
                                     d)))
                   ;; nicer to deal with keywords for project type internally
                   (:skip opts)
                   (update :skip (fn [skips]
                                   ;; a set is more natural for internal usage
                                   (into #{} (mapv keyword skips))))
                   (:files opts)
                   (update :files (fn [fs]
                                    (mapv #(update % :project-type keyword) fs))))
            ;; for now, sort by msg, I'd rather sort by user entry order, but that's a nitpick
            errors (sort-by :msg errors)
            warnings (sort-by :msg (deprecation-warnings opts))]
        (cond-> {}
          (seq warnings)
          (assoc :warnings warnings)

          (seq errors)
          (assoc :errors errors
                 ;; errors can scroll out of view if we were to provide full usage help, so present
                 ;; a brief note on how to get help instead.
                 :info help-on-help)

          :always
          (assoc :opts opts))))))

(defn completions-args?
  "Returns true if args request shell completion."
  [args]
  (= "org.babashka.cli/completions" (first args)))

(defn completions
  "Prints a shell completion snippet or completion candidates for args."
  [args]
  (cli/dispatch {:spec (dissoc cli-options :no-diff)
                 :fn (fn [_])}
                args
                {:prog "yeesun"}))
