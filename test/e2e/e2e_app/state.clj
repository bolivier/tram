(ns e2e-app.state)

(defonce db
  (atom {}))

(defn reset-db! []
  (reset! db {}))
